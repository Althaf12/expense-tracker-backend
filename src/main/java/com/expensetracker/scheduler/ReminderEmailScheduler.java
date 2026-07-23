package com.expensetracker.scheduler;

import com.expensetracker.model.User;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.ReminderEmailService;
import com.expensetracker.service.UserPreferencesService;
import com.expensetracker.util.CycleDateHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Daily scheduler that sends a reminder email to each user one day before
 * their monthly cycle end date, prompting them to update their expenses,
 * incomes, and estimates before the new cycle begins.
 *
 * <p>Fires at 09:00 every morning. A user receives an email today when
 * tomorrow is their effective cycle-end date:</p>
 * <ul>
 *   <li>{@code null} / {@code >= 31} (default): reminder fires on the second-to-last
 *       calendar day of the month (e.g. 30th in a 31-day month).</li>
 *   <li>{@code cycleDate = 25}: reminder fires on the 24th of each month.</li>
 *   <li>Short months: capped gracefully — e.g. {@code cycleDate = 30} in February
 *       sends the reminder on the 27th when the month has 28 days.</li>
 * </ul>
 */
@Component
public class ReminderEmailScheduler {

    private static final Logger logger = LoggerFactory.getLogger(ReminderEmailScheduler.class);

    private final ReminderEmailService reminderEmailService;
    private final UserRepository userRepository;
    private final UserPreferencesService userPreferencesService;

    public ReminderEmailScheduler(ReminderEmailService reminderEmailService,
                                   UserRepository userRepository,
                                   UserPreferencesService userPreferencesService) {
        this.reminderEmailService = reminderEmailService;
        this.userRepository = userRepository;
        this.userPreferencesService = userPreferencesService;
    }

    /**
     * Runs every day at 09:00. Sends a cycle-end reminder email to each user
     * whose effective cycle-end date falls tomorrow.
     */
    @Scheduled(cron = "0 0 9 * * ?")
    public void sendDailyCycleReminders() {
        if (!reminderEmailService.isMailServiceAvailable()) {
            logger.warn("ReminderEmailScheduler: mail service not configured, skipping reminder emails");
            return;
        }

        LocalDate today = LocalDate.now();
        logger.debug("ReminderEmailScheduler daily check running for date: {}", today);

        List<User> allUsers = userRepository.findAll();
        int sent = 0;
        int failed = 0;

        for (User user : allUsers) {
            try {
                Integer cycleDate = userPreferencesService.findByUserId(user.getUserId())
                        .map(UserPreferences::getMonthlyCycleDate)
                        .orElse(null);

                if (CycleDateHelper.shouldSendReminderToday(today, cycleDate)) {
                    LocalDate cycleEndDate = today.plusDays(1);
                    logger.info("Sending cycle reminder to userId={}, cycle end date={}",
                            user.getUserId(), cycleEndDate);
                    reminderEmailService.sendCycleReminderEmail(user.getUserId(), cycleEndDate);
                    sent++;
                }
            } catch (Exception e) {
                logger.error("Failed to send cycle reminder email to userId={}", user.getUserId(), e);
                failed++;
            }
        }

        if (sent > 0 || failed > 0) {
            logger.info("ReminderEmailScheduler: sent={}, failed={} on {}", sent, failed, today);
        }
    }
}
