package com.expensetracker.service;

import com.expensetracker.model.User;
import com.expensetracker.repository.ExpenseAdjustmentRepository;
import com.expensetracker.repository.ExpenseRepository;
import com.expensetracker.repository.IncomeRepository;
import com.expensetracker.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

/**
 * The two balances, and the denormalized {@code current_closing_balance} that keeps the second one.
 *
 * <ul>
 *   <li><b>Bank balance:</b> what the bank shows. Every income, expense and refund counts on its own date, whatever
 *       its month and however late it was entered: {@code bank_opening + incomes - expenses + refunds}.</li>
 *   <li><b>Current balance (the budget):</b> the same, up to the end of this month, but with the income month
 *       preference P (previous) the income received this month is kept aside for the next one.</li>
 * </ul>
 */
@Service
public class CurrentBalanceUpdateService {

    private static final Logger logger = LoggerFactory.getLogger(CurrentBalanceUpdateService.class);

    private final UserRepository userRepository;
    private final IncomeRepository incomeRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseAdjustmentRepository adjustmentRepository;
    private final UserPreferencesService userPreferencesService;
    private final java.time.Clock clock;

    @Autowired
    public CurrentBalanceUpdateService(UserRepository userRepository,
                                      IncomeRepository incomeRepository,
                                      ExpenseRepository expenseRepository,
                                      ExpenseAdjustmentRepository adjustmentRepository,
                                      UserPreferencesService userPreferencesService,
                                      java.time.Clock clock) {
        this.userRepository = userRepository;
        this.incomeRepository = incomeRepository;
        this.expenseRepository = expenseRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.userPreferencesService = userPreferencesService;
        this.clock = clock;
    }

    /**
     * Updates current_closing_balance for all users.
     * This is called by the monthly scheduler after the monthly balance snapshot.
     */
    @CacheEvict(cacheNames = "users", allEntries = true)
    @Transactional
    public void updateCurrentBalanceForAllUsers() {
        List<User> allUsers = userRepository.findAll();
        logger.info("Starting current balance update for {} users", allUsers.size());

        int successCount = 0;
        int errorCount = 0;

        for (User user : allUsers) {
            try {
                updateCurrentBalanceForUser(user.getUserId());
                successCount++;
            } catch (Exception e) {
                logger.error("Failed to update current balance for userId: {}", user.getUserId(), e);
                errorCount++;
            }
        }

        logger.info("Current balance update complete: {} successful, {} errors", successCount, errorCount);
    }

    /**
     * Updates current_closing_balance for a single user based on their
     * income month preference.
     */
    @Transactional
    public void updateCurrentBalanceForUser(String userId) {
        if (userId == null || userId.isBlank()) {
            logger.warn("Invalid userId provided: {}", userId);
            return;
        }

        Optional<User> userOpt = userRepository.findById(userId);
        if (userOpt.isEmpty()) {
            logger.warn("User not found: {}", userId);
            return;
        }

        User user = userOpt.get();
        user.setCurrentClosingBalance(budget(user, YearMonth.now(clock)));
        userRepository.save(user);
        logger.info("Updated current_closing_balance for userId={}: {}", userId, user.getCurrentClosingBalance());
    }

    /** True when income counts for the month after it is received (the default). */
    public boolean keepsIncomeForNextMonth(String userId) {
        return userPreferencesService.findByUserId(userId).map(p -> !"C".equalsIgnoreCase(p.getIncomeMonth())).orElse(true);
    }

    /** What the bank shows at the end of the given day. */
    public BigDecimal bankBalance(User user, LocalDate day) {
        String id = user.getUserId();
        BigDecimal opening = user.getBankOpening() != null ? user.getBankOpening() : BigDecimal.ZERO;
        return opening.add(incomeRepository.totalUntil(id, day)).subtract(expenseRepository.totalUntil(id, day))
                .add(adjustmentRepository.totalCompletedUntil(id, day));
    }

    /** Income received in the month that is kept for the next one; zero when income counts for its own month. */
    public BigDecimal heldIncome(String userId, YearMonth month) {
        if (!keepsIncomeForNextMonth(userId)) return BigDecimal.ZERO;
        return incomeRepository.totalUntil(userId, month.atEndOfMonth())
                .subtract(incomeRepository.totalUntil(userId, month.atDay(1).minusDays(1)));
    }

    /** What a month has left at its end, by what is entered so far. */
    public BigDecimal budget(User user, YearMonth month) {
        return bankBalance(user, month.atEndOfMonth()).subtract(heldIncome(user.getUserId(), month));
    }

    /** Makes the bank balance of that day the given amount, by moving what it counts from. */
    @CacheEvict(cacheNames = "users", allEntries = true)
    @Transactional
    public void setBankBalance(String userId, BigDecimal amount, LocalDate day) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new com.expensetracker.exception.UserNotFoundException(userId));
        shiftBankOpening(user, amount.subtract(bankBalance(user, day)));
    }

    /** Moves both balances by the given amount. */
    @CacheEvict(cacheNames = "users", allEntries = true)
    @Transactional
    public void shiftBankOpening(User user, BigDecimal by) {
        BigDecimal opening = user.getBankOpening() != null ? user.getBankOpening() : BigDecimal.ZERO;
        user.setBankOpening(opening.add(by));
        user.setCurrentClosingBalance(budget(user, YearMonth.now(clock)));
        userRepository.save(user);
        logger.info("Bank balance of userId={} moved by {}", user.getUserId(), by);
    }
}
