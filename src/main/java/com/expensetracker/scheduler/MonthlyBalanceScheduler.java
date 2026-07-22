package com.expensetracker.scheduler;

import com.expensetracker.model.User;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.service.MonthlyBalanceService;
import com.expensetracker.service.UserPreferencesService;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.util.CycleDateHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * Daily scheduler that generates a monthly balance snapshot for each user
 * whose monthly cycle ends on "yesterday".
 *
 * <p>The firing day per user = (monthlyCycleDate + 1). For example:</p>
 * <ul>
 *   <li>null / 31 → fires on 1st of every month (last calendar day behaviour)</li>
 *   <li>25 → fires on the 26th of every month</li>
 *   <li>29 / 30 → fires on Mar 1 in a 28-day February, otherwise on the 30th/31st</li>
 * </ul>
 */
@Component
public class MonthlyBalanceScheduler {

    private static final Logger logger = LoggerFactory.getLogger(MonthlyBalanceScheduler.class);

    private final MonthlyBalanceService monthlyBalanceService;
    private final UserRepository userRepository;
    private final UserPreferencesService userPreferencesService;

    public MonthlyBalanceScheduler(MonthlyBalanceService monthlyBalanceService,
                                   UserRepository userRepository,
                                   UserPreferencesService userPreferencesService) {
        this.monthlyBalanceService = monthlyBalanceService;
        this.userRepository = userRepository;
        this.userPreferencesService = userPreferencesService;
    }

    /**
     * Runs every day at 00:00. For each user whose cycle ended yesterday,
     * generates the monthly balance snapshot for the calendar month containing yesterday.
     */
    @Scheduled(cron = "0 0 0 * * ?")
    public void runDailyMonthlyBalanceCheck() {
        LocalDate today = LocalDate.now();
        logger.debug("MonthlyBalanceScheduler daily check running for date: {}", today);

        List<User> allUsers = userRepository.findAll();
        int processed = 0;

        for (User user : allUsers) {
            try {
                Integer cycleDate = userPreferencesService.findByUserId(user.getUserId())
                        .map(UserPreferences::getMonthlyCycleDate)
                        .orElse(null);

                if (CycleDateHelper.shouldFireToday(today, cycleDate)) {
                    YearMonth targetMonth = CycleDateHelper.resolveTargetMonth(today);
                    logger.info("Monthly balance cycle triggered for userId={} → generating balance for {}",
                            user.getUserId(), targetMonth);
                    monthlyBalanceService.generateForUserAndMonth(user.getUserId(), targetMonth);
                    processed++;
                }
            } catch (Exception e) {
                logger.error("Error generating monthly balance for userId={}", user.getUserId(), e);
            }
        }

        if (processed > 0) {
            logger.info("MonthlyBalanceScheduler: processed {} user(s) on {}", processed, today);
        }
    }
}
