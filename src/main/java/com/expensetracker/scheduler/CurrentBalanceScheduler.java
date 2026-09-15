package com.expensetracker.scheduler;

import com.expensetracker.service.CurrentBalanceUpdateService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Monthly scheduler that updates {@code current_closing_balance} for all users.
 *
 * <p>Runs at 00:05 on the 1st of every month — 5 minutes after MonthlyBalanceScheduler
 * (00:00) and 4 minutes after EstimatesScheduler (00:01) to ensure both have completed.</p>
 *
 * <p>The balance formula is determined per user by their {@code income_month} preference:</p>
 * <ul>
 *   <li><b>P (Previous):</b> prev_month_closing + prev_month_income − current_month_expenses</li>
 *   <li><b>C (Current):</b>  prev_month_closing + current_month_income − current_month_expenses</li>
 * </ul>
 */
@Component
public class CurrentBalanceScheduler {

    private static final Logger logger = LoggerFactory.getLogger(CurrentBalanceScheduler.class);

    private final CurrentBalanceUpdateService currentBalanceUpdateService;

    public CurrentBalanceScheduler(CurrentBalanceUpdateService currentBalanceUpdateService) {
        this.currentBalanceUpdateService = currentBalanceUpdateService;
    }

    /**
     * Runs at 00:05 on the 1st of every month.
     * Recalculates and persists current closing balance for all users.
     * Cron: "0 5 0 1 * ?" — second minute hour day-of-month month day-of-week
     */
    @Scheduled(cron = "0 5 0 1 * ?")
    public void runMonthlyCurrentBalanceUpdate() {
        logger.info("CurrentBalanceScheduler triggered — updating current balance for all users");

        try {
            currentBalanceUpdateService.updateCurrentBalanceForAllUsers();
            logger.info("CurrentBalanceScheduler complete");
        } catch (Exception e) {
            logger.error("Error during monthly current balance update", e);
        }
    }
}
