package com.expensetracker.scheduler;

import com.expensetracker.model.User;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.AccountService;
import com.expensetracker.service.ReminderEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Monthly scheduler that sends a reminder email to all users on the last day of
 * every month at 09:00, prompting them to update their expenses, incomes, and
 * estimates before the new month begins.
 */
@Component
public class ReminderEmailScheduler {

    private static final Logger logger = LoggerFactory.getLogger(ReminderEmailScheduler.class);

    private final ReminderEmailService reminderEmailService;
    private final UserRepository userRepository;

    public ReminderEmailScheduler(ReminderEmailService reminderEmailService,
                                   UserRepository userRepository) {
        this.reminderEmailService = reminderEmailService;
        this.userRepository = userRepository;
    }

    /**
     * Runs at 09:00 on the last day of every month.
     * Sends a month-end reminder to all users.
     * Cron: "0 0 9 L * ?" — second minute hour last-day-of-month month day-of-week
     */
    @Scheduled(cron = "0 0 9 L * ?")
    public void sendMonthEndReminders() {
        if (!reminderEmailService.isMailServiceAvailable()) {
            logger.warn("ReminderEmailScheduler: mail service not configured, skipping reminder emails");
            return;
        }

        LocalDate today = LocalDate.now();
        logger.info("ReminderEmailScheduler triggered on {} — sending month-end reminders", today);

        List<User> allUsers = userRepository.findAll();
        int sent = 0;
        int failed = 0;

        for (User user : allUsers) {
            if (AccountService.CLOSING.equals(user.getStatus())) continue;
            if (user.getEmail() == null || user.getEmail().isBlank()) {
                logger.warn("Skipping month-end reminder for userId={} because no email is configured", user.getUserId());
                failed++;
                continue;
            }
            try {
                reminderEmailService.sendCycleReminderEmail(user.getEmail().trim(), today.plusDays(1));
                sent++;
            } catch (Exception e) {
                logger.error("Failed to send month-end reminder email to userId={}", user.getUserId(), e);
                failed++;
            }
        }

        logger.info("ReminderEmailScheduler complete: sent={}, failed={}", sent, failed);
    }
}
