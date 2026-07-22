package com.expensetracker.scheduler;

import com.expensetracker.model.User;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.CurrentBalanceUpdateService;
import com.expensetracker.service.UserPreferencesService;
import com.expensetracker.util.CycleDateHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Daily scheduler that updates {@code current_closing_balance} for each user
 * whose monthly cycle ends on "yesterday".
 *
 * <p>Runs at 00:05 (5 minutes after MonthlyBalanceScheduler at 00:00 and
 * 4 minutes after EstimatesScheduler at 00:01) to ensure both the monthly
 * balance snapshot and the estimates sync have completed.</p>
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
    private final UserRepository userRepository;
    private final UserPreferencesService userPreferencesService;

    public CurrentBalanceScheduler(CurrentBalanceUpdateService currentBalanceUpdateService,
                                   UserRepository userRepository,
                                   UserPreferencesService userPreferencesService) {
        this.currentBalanceUpdateService = currentBalanceUpdateService;
        this.userRepository = userRepository;
        this.userPreferencesService = userPreferencesService;
    }

    /**
     * Runs every day at 00:05. For each user whose cycle ended yesterday,
     * recalculates and persists their current closing balance.
     */
    @Scheduled(cron = "0 5 0 * * ?")
    public void runDailyCurrentBalanceUpdate() {
        LocalDate today = LocalDate.now();
        logger.debug("CurrentBalanceScheduler daily check running for date: {}", today);

        List<User> allUsers = userRepository.findAll();
        int processed = 0;

        for (User user : allUsers) {
            try {
                Integer cycleDate = userPreferencesService.findByUserId(user.getUserId())
                        .map(UserPreferences::getMonthlyCycleDate)
                        .orElse(null);

                if (CycleDateHelper.shouldFireToday(today, cycleDate)) {
                    logger.info("Current balance update cycle triggered for userId={}", user.getUserId());
                    currentBalanceUpdateService.updateCurrentBalanceForUser(user.getUserId());
                    processed++;
                }
            } catch (Exception e) {
                logger.error("Error updating current balance for userId={}", user.getUserId(), e);
            }
        }

        if (processed > 0) {
            logger.info("CurrentBalanceScheduler: processed {} user(s) on {}", processed, today);
        }
    }
}
