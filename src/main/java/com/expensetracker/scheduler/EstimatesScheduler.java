package com.expensetracker.scheduler;

import com.expensetracker.service.IncomeEstimatesService;
import com.expensetracker.service.UserExpensesEstimatesService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Monthly scheduler that syncs estimates → actual tables for all users.
 *
 * <p>Order:</p>
 * <ol>
 *   <li>UserExpensesEstimates (+ CreditCardEstimates) → user_expenses</li>
 *   <li>IncomeEstimates → income (estimates are preserved, CC estimates are deleted)</li>
 * </ol>
 *
 * <p>Runs at 00:01 on the 1st of every month (one minute after MonthlyBalanceScheduler).</p>
 */
@Component
public class EstimatesScheduler {

    private static final Logger logger = LoggerFactory.getLogger(EstimatesScheduler.class);

    private final UserExpensesEstimatesService userExpensesEstimatesService;
    private final IncomeEstimatesService incomeEstimatesService;

    public EstimatesScheduler(UserExpensesEstimatesService userExpensesEstimatesService,
                               IncomeEstimatesService incomeEstimatesService) {
        this.userExpensesEstimatesService = userExpensesEstimatesService;
        this.incomeEstimatesService = incomeEstimatesService;
    }

    /**
     * Runs at 00:01 on the 1st of every month.
     * Syncs all users' estimates into the actual expense and income tables.
     * Cron: "0 1 0 1 * ?" — second minute hour day-of-month month day-of-week
     */
    @Scheduled(cron = "0 1 0 1 * ?")
    public void runMonthlyEstimatesSync() {
        logger.info("EstimatesScheduler triggered — syncing estimates for all users");

        try {
            // 1. Expense estimates + credit card estimates → user_expenses (CC estimates deleted after)
            userExpensesEstimatesService.syncAllUsersEstimatesToUserExpenses();

            // 2. Income estimates → income (estimates preserved)
            int incomeCount = incomeEstimatesService.syncAllIncomeEstimatesToIncome();

            logger.info("EstimatesScheduler complete: income records copied={}", incomeCount);
        } catch (Exception e) {
            logger.error("Error during monthly estimates sync", e);
        }
    }
}
