package com.expensetracker.service;

import com.expensetracker.dto.IncomeEstimatesRequest;
import com.expensetracker.dto.IncomeEstimatesResponse;
import com.expensetracker.exception.IncomeEstimatesNotFoundException;
import com.expensetracker.model.Income;
import com.expensetracker.model.IncomeEstimates;
import com.expensetracker.repository.IncomeEstimatesRepository;
import com.expensetracker.repository.IncomeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
public class IncomeEstimatesService {

    private static final Logger logger = LoggerFactory.getLogger(IncomeEstimatesService.class);

    private final IncomeEstimatesRepository incomeEstimatesRepository;
    private final IncomeRepository incomeRepository;
    private final Clock clock;

    @Autowired
    public IncomeEstimatesService(IncomeEstimatesRepository incomeEstimatesRepository,
                                  IncomeRepository incomeRepository,
                                  Clock clock) {
        this.incomeEstimatesRepository = incomeEstimatesRepository;
        this.incomeRepository = incomeRepository;
        this.clock = clock;
    }

    // ─── Find All ─────────────────────────────────────────────────────────────

    public List<IncomeEstimatesResponse> findAll(String userId) {
        return incomeEstimatesRepository.findByUserIdOrderByYearDescMonthAsc(userId)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    // ─── Find by Month & Year ─────────────────────────────────────────────────

    public List<IncomeEstimatesResponse> findByMonthAndYear(String userId, String month, Integer year) {
        return incomeEstimatesRepository
                .findByUserIdAndMonthAndYearOrderByReceivedDateAsc(userId, month, year)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    // ─── Add ─────────────────────────────────────────────────────────────────

    @Transactional
    public IncomeEstimatesResponse add(String userId, IncomeEstimatesRequest request) {
        validateRequest(request, true);

        IncomeEstimates estimate = new IncomeEstimates();
        estimate.setUserId(userId);
        estimate.setSource(request.getSource() != null && !request.getSource().isBlank()
                ? request.getSource().trim() : "Salary");
        estimate.setAmount(request.getAmount());
        estimate.setReceivedDate(request.getReceivedDate());
        estimate.setReceivedDay(request.getReceivedDate().getDayOfMonth());
        estimate.setMonth(request.getMonth().trim());
        estimate.setYear(request.getYear());
        estimate.setLastUpdateTmstp(LocalDateTime.now());

        IncomeEstimates saved = incomeEstimatesRepository.save(estimate);
        logger.info("Added income estimate id={} for userId={}", saved.getIncomeEstimatesId(), userId);
        return toResponse(saved);
    }

    // ─── Update ───────────────────────────────────────────────────────────────

    @Transactional
    public IncomeEstimatesResponse update(String userId, Integer id, IncomeEstimatesRequest request) {
        IncomeEstimates estimate = incomeEstimatesRepository.findByIncomeEstimatesIdAndUserId(id, userId)
                .orElseThrow(() -> new IncomeEstimatesNotFoundException(id));

        if (request.getSource() != null && !request.getSource().isBlank()) {
            estimate.setSource(request.getSource().trim());
        }
        if (request.getAmount() != null) {
            if (request.getAmount().signum() <= 0) {
                throw new IllegalArgumentException("amount must be greater than zero");
            }
            estimate.setAmount(request.getAmount());
        }
        if (request.getReceivedDate() != null) {
            estimate.setReceivedDate(request.getReceivedDate());
            estimate.setReceivedDay(request.getReceivedDate().getDayOfMonth());
        }
        if (request.getMonth() != null && !request.getMonth().isBlank()) {
            estimate.setMonth(request.getMonth().trim());
        }
        if (request.getYear() != null) {
            estimate.setYear(request.getYear());
        }
        estimate.setLastUpdateTmstp(LocalDateTime.now());

        IncomeEstimates saved = incomeEstimatesRepository.save(estimate);
        logger.info("Updated income estimate id={} for userId={}", id, userId);
        return toResponse(saved);
    }

    // ─── Delete ───────────────────────────────────────────────────────────────

    @Transactional
    public void delete(String userId, Integer id) {
        IncomeEstimates estimate = incomeEstimatesRepository.findByIncomeEstimatesIdAndUserId(id, userId)
                .orElseThrow(() -> new IncomeEstimatesNotFoundException(id));
        incomeEstimatesRepository.delete(estimate);
        logger.info("Deleted income estimate id={} for userId={}", id, userId);
    }

    // ─── Monthly Sync: IncomeEstimates → Income ───────────────────────────────

    /**
     * Runs on the 1st: copies the income estimates of every user to their income and moves each
     * estimate on to the next month, so that it is ready to be copied again. Estimates for a
     * later month wait for that month.
     *
     * @return number of income records inserted
     */
    @Transactional
    @CacheEvict(cacheNames = "incomes", allEntries = true)
    public int syncAllIncomeEstimatesToIncome() {
        YearMonth now = YearMonth.now(clock);
        int count = 0;
        for (IncomeEstimates estimate : incomeEstimatesRepository.findAll()) {
            YearMonth month = monthOf(estimate);
            if (month.isAfter(now)) continue;

            Income income = new Income();
            income.setUserId(estimate.getUserId());
            income.setSource(estimate.getSource());
            income.setAmount(estimate.getAmount());
            income.setReceivedDate(estimate.getReceivedDate());
            income.setMonth(estimate.getMonth());
            income.setYear(estimate.getYear());
            income.setLastUpdateTmstp(LocalDateTime.now());
            incomeRepository.save(income);
            count++;

            YearMonth next = month.plusMonths(1);
            moveTo(estimate, month, next.isBefore(now) ? now : next);
            incomeEstimatesRepository.save(estimate);
        }
        logger.info("Income estimates sync complete: {} records copied to income, estimates moved to the next month", count);
        return count;
    }

    private static void moveTo(IncomeEstimates estimate, YearMonth from, YearMonth to) {
        LocalDate date = estimate.getReceivedDate();
        int day = estimate.getReceivedDay() != null ? estimate.getReceivedDay() : date.getDayOfMonth();
        // The date may lie in another month than the one it counts for; that distance stays
        YearMonth received = YearMonth.from(date).plusMonths(ChronoUnit.MONTHS.between(from, to));
        estimate.setReceivedDate(received.atDay(Math.min(day, received.lengthOfMonth())));
        estimate.setMonth(to.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        estimate.setYear(to.getYear());
    }

    private static YearMonth monthOf(IncomeEstimates estimate) {
        try {
            return YearMonth.of(estimate.getYear(), Month.valueOf(estimate.getMonth().trim().toUpperCase(Locale.ENGLISH)));
        } catch (IllegalArgumentException notAMonthName) {
            return YearMonth.from(estimate.getReceivedDate());
        }
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private void validateRequest(IncomeEstimatesRequest request, boolean isCreate) {
        if (request == null) {
            throw new IllegalArgumentException("request body is required");
        }
        if (isCreate) {
            if (request.getAmount() == null) {
                throw new IllegalArgumentException("amount is required");
            }
            if (request.getReceivedDate() == null) {
                throw new IllegalArgumentException("receivedDate is required");
            }
            if (request.getMonth() == null || request.getMonth().isBlank()) {
                throw new IllegalArgumentException("month is required");
            }
            if (request.getYear() == null) {
                throw new IllegalArgumentException("year is required");
            }
        }
        if (request.getAmount() != null && request.getAmount().signum() <= 0) {
            throw new IllegalArgumentException("amount must be greater than zero");
        }
    }

    private IncomeEstimatesResponse toResponse(IncomeEstimates e) {
        IncomeEstimatesResponse r = new IncomeEstimatesResponse();
        r.setIncomeEstimatesId(e.getIncomeEstimatesId());
        r.setUserId(e.getUserId());
        r.setSource(e.getSource());
        r.setAmount(e.getAmount());
        r.setReceivedDate(e.getReceivedDate());
        r.setLastUpdateTmstp(e.getLastUpdateTmstp());
        r.setMonth(e.getMonth());
        r.setYear(e.getYear());
        return r;
    }
}
