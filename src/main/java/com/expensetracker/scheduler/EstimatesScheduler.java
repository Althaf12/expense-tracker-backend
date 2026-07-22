package com.expensetracker.scheduler;

import com.expensetracker.model.User;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.IncomeEstimatesService;
import com.expensetracker.service.UserExpensesEstimatesService;
import com.expensetracker.service.UserPreferencesService;
import com.expensetracker.util.CycleDateHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Daily scheduler that syncs estimates → actual tables for each user whose
 * monthly cycle ends on "yesterday".
 *
 * <p>Order per user:</p>
 * <ol>
 *   <li>UserExpensesEstimates (+ CreditCardEstimates) → user_expenses</li>
 *   <li>IncomeEstimates → income (estimates are preserved, CC estimates are deleted)</li>
 * </ol>
 *
 * <p>Runs at 00:01 (one minute after MonthlyBalanceScheduler at 00:00) to avoid
 * any race condition with the balance snapshot.</p>
 */
@Component
public class EstimatesScheduler {

    private static final Logger logger = LoggerFactory.getLogger(EstimatesScheduler.class);

    private final UserExpensesEstimatesService userExpensesEstimatesService;
    private final IncomeEstimatesService incomeEstimatesService;
    private final UserRepository userRepository;
    private final UserPreferencesService userPreferencesService;

    public EstimatesScheduler(UserExpensesEstimatesService userExpensesEstimatesService,
                               IncomeEstimatesService incomeEstimatesService,
                               UserRepository userRepository,
                               UserPreferencesService userPreferencesService) {
        this.userExpensesEstimatesService = userExpensesEstimatesService;
        this.incomeEstimatesService = incomeEstimatesService;
        this.userRepository = userRepository;
        this.userPreferencesService = userPreferencesService;
    }

    /**
     * Runs every day at 00:01. For each user whose cycle ended yesterday,
     * syncs their estimates into the actual expense and income tables.
     */
    @Scheduled(cron = "0 1 0 * * ?")
    public void runDailyEstimatesSync() {
        LocalDate today = LocalDate.now();
        logger.debug("EstimatesScheduler daily check running for date: {}", today);

        List<User> allUsers = userRepository.findAll();
        int processed = 0;

        for (User user : allUsers) {
            try {
                Integer cycleDate = userPreferencesService.findByUserId(user.getUserId())
                        .map(UserPreferences::getMonthlyCycleDate)
                        .orElse(null);

                if (CycleDateHelper.shouldFireToday(today, cycleDate)) {
                    logger.info("Estimates sync cycle triggered for userId={}", user.getUserId());

                    // 1. Expense estimates + credit card estimates → user_expenses
                    userExpensesEstimatesService.syncEstimatesForUser(user.getUserId());

                    // 2. Income estimates → income (estimates preserved)
                    incomeEstimatesService.syncIncomeEstimatesForUser(user.getUserId());

                    processed++;
                }
            } catch (Exception e) {
                logger.error("Error during estimates sync for userId={}", user.getUserId(), e);
            }
        }

        if (processed > 0) {
            logger.info("EstimatesScheduler: processed {} user(s) on {}", processed, today);
        }
    }
}
