package com.expensetracker.service;

import com.expensetracker.model.MonthlyBalance;
import com.expensetracker.model.Income;
import com.expensetracker.model.Expense;
import com.expensetracker.repository.MonthlyBalanceRepository;
import com.expensetracker.repository.IncomeRepository;
import com.expensetracker.repository.ExpenseRepository;
import com.expensetracker.repository.ExpenseAdjustmentRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.model.User;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.exception.MonthlyBalanceNotFoundException;
import com.expensetracker.exception.UserNotFoundException;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.util.Constants;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

@Service
@CacheConfig(cacheNames = "monthlyBalances")
public class MonthlyBalanceService {

    private static final Logger logger = LoggerFactory.getLogger(MonthlyBalanceService.class);

    private final MonthlyBalanceRepository monthlyBalanceRepository;
    private final UserRepository userRepository;
    private final CurrentBalanceUpdateService currentBalanceUpdateService;
    private final java.time.Clock clock;
    private final ClosingBalanceService closingBalanceService;

    public MonthlyBalanceService(MonthlyBalanceRepository monthlyBalanceRepository,
                                 UserRepository userRepository,
                                 CurrentBalanceUpdateService currentBalanceUpdateService,
                                 java.time.Clock clock,
                                 ClosingBalanceService closingBalanceService) {
        this.monthlyBalanceRepository = monthlyBalanceRepository;
        this.userRepository = userRepository;
        this.currentBalanceUpdateService = currentBalanceUpdateService;
        this.clock = clock;
        this.closingBalanceService = closingBalanceService;
    }

    @Cacheable(key = "#userId + ':latest'")
    public Optional<MonthlyBalance> findLatestForUser(String userId) {
        return monthlyBalanceRepository.findTopByUserIdOrderByYearDescMonthDesc(userId);
    }

    @Cacheable(key = "#userId + ':' + #year + ':' + #month")
    public Optional<MonthlyBalance> findByUserIdYearMonth(String userId, int year, int month) {
        return monthlyBalanceRepository.findByUserIdAndYearAndMonth(userId, year, month);
    }

    /**
     * Get all monthly balances for a user (unpaginated).
     */
    public List<MonthlyBalance> findAllByUserId(String userId) {
        validateUserExists(userId);
        return monthlyBalanceRepository.findByUserIdOrderByYearDescMonthDesc(userId);
    }

    /**
     * Get all monthly balances for a user (paginated).
     */
    @Cacheable(key = "#userId + ':pg:' + #page + ':sz:' + #size")
    public Page<MonthlyBalance> findAllByUserId(String userId, int page, int size) {
        validateUserExists(userId);
        if (!Constants.ALLOWED_PAGE_SIZES.contains(size)) {
            throw new BadRequestException("Invalid page size. Allowed values: " + Constants.ALLOWED_PAGE_SIZES);
        }
        PageRequest pageRequest = PageRequest.of(Math.max(0, page), size);
        return monthlyBalanceRepository.findByUserIdOrderByYearDescMonthDesc(userId, pageRequest);
    }

    /**
     * Update an existing monthly balance record.
     * Only updates the fields that are provided (non-null).
     */
    @Transactional
    @CacheEvict(allEntries = true)
    public MonthlyBalance updateMonthlyBalance(String userId, int year, int month,
                                                BigDecimal openingBalance, BigDecimal closingBalance) {
        validateUserExists(userId);

        // Validate month range
        if (month < 1 || month > 12) {
            throw new BadRequestException("Month must be between 1 and 12");
        }

        // Validate year range
        if (year < 2000 || year > 2100) {
            throw new BadRequestException("Year must be between 2000 and 2100");
        }

        Optional<MonthlyBalance> existingOpt = monthlyBalanceRepository.findByUserIdAndYearAndMonth(userId, year, month);
        if (existingOpt.isEmpty()) {
            throw new MonthlyBalanceNotFoundException(userId, year, month);
        }

        MonthlyBalance mb = existingOpt.get();

        // Update only provided fields
        if (openingBalance != null) {
            mb.setOpeningBalance(openingBalance);
        }
        // Correcting the month that closed last moves today's balance with it
        BigDecimal correction = BigDecimal.ZERO;
        if (closingBalance != null) {
            if (YearMonth.of(year, month).equals(YearMonth.now(clock).minusMonths(1))) {
                correction = closingBalance.subtract(mb.getClosingBalance() != null ? mb.getClosingBalance() : BigDecimal.ZERO);
            }
            mb.setClosingBalance(closingBalance);
        }

        // Update timestamp
        mb.setCreatedTmstp(LocalDateTime.now());

        logger.info("Updated monthly balance for userId={} for {}-{}: opening={}, closing={}",
                userId, year, month, mb.getOpeningBalance(), mb.getClosingBalance());
        MonthlyBalance saved = monthlyBalanceRepository.save(mb);
        if (correction.signum() != 0) {
            BigDecimal by = correction;
            userRepository.findById(userId).ifPresent(u -> currentBalanceUpdateService.shiftBankOpening(u, by));
        }
        return saved;
    }

    private void validateUserExists(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new BadRequestException("userId is required");
        }
        if (!userRepository.existsByUserId(userId.trim())) {
            throw new UserNotFoundException(userId);
        }
    }

    private BigDecimal previousMonthClosingBalance(String userId, YearMonth targetMonth) {
        // previous month
        YearMonth prev = targetMonth.minusMonths(1);
        Optional<MonthlyBalance> prevBalance = monthlyBalanceRepository.findByUserIdAndYearAndMonth(userId, prev.getYear(), prev.getMonthValue());
        return prevBalance.map(MonthlyBalance::getClosingBalance).orElse(BigDecimal.ZERO);
    }

    @Transactional
    @CacheEvict(allEntries = true)
    public MonthlyBalance generateForUserAndMonth(String userId, YearMonth targetMonth) {
        // ensure idempotency
        Optional<MonthlyBalance> existing = monthlyBalanceRepository.findByUserIdAndYearAndMonth(userId, targetMonth.getYear(), targetMonth.getMonthValue());
        if (existing.isPresent()) {
            logger.info("Monthly balance already exists for userId {} for {}-{}", userId, targetMonth.getYear(), targetMonth.getMonthValue());
            return existing.get();
        }

        BigDecimal opening = previousMonthClosingBalance(userId, targetMonth);
        // From the bank balance, so that entries made after an earlier month closed are not lost
        BigDecimal closing = userRepository.findById(userId)
                .map(u -> currentBalanceUpdateService.budget(u, targetMonth)).orElse(opening);

        MonthlyBalance mb = new MonthlyBalance();
        mb.setUserId(userId);
        mb.setYear(targetMonth.getYear());
        mb.setMonth(targetMonth.getMonthValue());
        mb.setOpeningBalance(opening);
        mb.setClosingBalance(closing);

        logger.info("Generated monthly balance for userId {} for {}-{}: opening={}, closing={}",
                userId, targetMonth.getYear(), targetMonth.getMonthValue(), opening, closing);
        MonthlyBalance saved = monthlyBalanceRepository.save(mb);
        closingBalanceService.recalculate(userId);
        return saved;
    }

    @Transactional
    @CacheEvict(allEntries = true)
    public void generateForAllUsersAndMonth(YearMonth targetMonth) {
        List<User> users = userRepository.findAll();
        logger.info("Generating monthly balances for {} users for {}-{}", users.size(), targetMonth.getYear(), targetMonth.getMonthValue());
        for (User u : users) {
            generateForUserAndMonth(u.getUserId(), targetMonth);
        }
    }
}
