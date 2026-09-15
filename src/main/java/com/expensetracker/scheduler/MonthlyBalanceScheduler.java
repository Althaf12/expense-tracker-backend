package com.expensetracker.scheduler;

import com.expensetracker.model.User;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.MonthlyBalanceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.List;

/**
 * Monthly scheduler that generates a monthly balance snapshot for all users.
 * Runs at 00:00 on the 1st of every month, capturing the previous month's balance.
 */
@Component
public class MonthlyBalanceScheduler {

    private static final Logger logger = LoggerFactory.getLogger(MonthlyBalanceScheduler.class);

    private final MonthlyBalanceService monthlyBalanceService;
    private final UserRepository userRepository;

    public MonthlyBalanceScheduler(MonthlyBalanceService monthlyBalanceService,
                                   UserRepository userRepository) {
        this.monthlyBalanceService = monthlyBalanceService;
        this.userRepository = userRepository;
    }

    /**
     * Runs at 00:00 on the 1st of every month.
     * Generates the monthly balance snapshot for the previous month for all users.
     * Cron: "0 0 0 1 * ?" — second minute hour day-of-month month day-of-week
     */
    @Scheduled(cron = "0 0 0 1 * ?")
    public void runMonthlyBalanceSnapshot() {
        YearMonth targetMonth = YearMonth.now().minusMonths(1);
        logger.info("MonthlyBalanceScheduler triggered — generating balance for {}", targetMonth);

        List<User> allUsers = userRepository.findAll();
        int processed = 0;

        for (User user : allUsers) {
            try {
                monthlyBalanceService.generateForUserAndMonth(user.getUserId(), targetMonth);
                processed++;
            } catch (Exception e) {
                logger.error("Error generating monthly balance for userId={}", user.getUserId(), e);
            }
        }

        logger.info("MonthlyBalanceScheduler complete: processed {} user(s) for {}", processed, targetMonth);
    }
}
