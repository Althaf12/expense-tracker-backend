package com.expensetracker.admin.controller;

import com.expensetracker.model.User;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.service.CurrentBalanceUpdateService;
import com.expensetracker.service.IncomeEstimatesService;
import com.expensetracker.service.ReminderEmailService;
import com.expensetracker.service.UserExpensesEstimatesService;
import com.expensetracker.service.UserPreferencesService;
import com.expensetracker.util.CycleDateHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Admin endpoints to manually trigger scheduled tasks for testing purposes.
 *
 * Security: covered by the existing permitAll rule for /api/admin/** in SecurityConfig.
 * Restrict or remove these endpoints in production.
 */
@RestController
@RequestMapping("/api/admin/scheduler")
public class AdminSchedulerController {

    private static final Logger logger = LoggerFactory.getLogger(AdminSchedulerController.class);

    private final UserExpensesEstimatesService userExpensesEstimatesService;
    private final IncomeEstimatesService incomeEstimatesService;
    private final CurrentBalanceUpdateService currentBalanceUpdateService;
    private final ReminderEmailService reminderEmailService;
    private final UserRepository userRepository;
    private final UserPreferencesService userPreferencesService;

    public AdminSchedulerController(UserExpensesEstimatesService userExpensesEstimatesService,
                                    IncomeEstimatesService incomeEstimatesService,
                                    CurrentBalanceUpdateService currentBalanceUpdateService,
                                    ReminderEmailService reminderEmailService,
                                    UserRepository userRepository,
                                    UserPreferencesService userPreferencesService) {
        this.userExpensesEstimatesService = userExpensesEstimatesService;
        this.incomeEstimatesService = incomeEstimatesService;
        this.currentBalanceUpdateService = currentBalanceUpdateService;
        this.reminderEmailService = reminderEmailService;
        this.userRepository = userRepository;
        this.userPreferencesService = userPreferencesService;
    }

    /**
     * Manually trigger the estimates sync (expenses + income + credit cards).
     * Normally runs at 00:01 on the 1st of each month.
     *
     * POST /api/admin/scheduler/run-estimates-sync
     */
    @PostMapping("/run-estimates-sync")
    public ResponseEntity<?> runEstimatesSync() {
        logger.warn("Admin manually triggered estimates sync");

        try {
            // Sync expense estimates
            userExpensesEstimatesService.syncAllUsersEstimatesToUserExpenses();

            // Sync income estimates (but don't delete them)
            int incomeCount = incomeEstimatesService.syncAllIncomeEstimatesToIncome();

            logger.info("Admin estimates sync completed successfully");
            return ResponseEntity.ok(Map.of(
                    "status", "success",
                    "message", "Estimates sync completed",
                    "incomeRecordsCopied", incomeCount
            ));
        } catch (Exception e) {
            logger.error("Error during admin estimates sync", e);
            return ResponseEntity.status(500).body(Map.of(
                    "status", "error",
                    "message", "Error during estimates sync: " + e.getMessage()
            ));
        }
    }

    /**
     * Manually trigger the current balance update for all users.
     * Normally runs at 00:05 on the 1st of each month.
     *
     * POST /api/admin/scheduler/run-current-balance-update
     */
    @PostMapping("/run-current-balance-update")
    public ResponseEntity<?> runCurrentBalanceUpdate() {
        logger.warn("Admin manually triggered current balance update");

        try {
            currentBalanceUpdateService.updateCurrentBalanceForAllUsers();

            logger.info("Admin current balance update completed successfully");
            return ResponseEntity.ok(Map.of(
                    "status", "success",
                    "message", "Current balance update completed for all users"
            ));
        } catch (Exception e) {
            logger.error("Error during admin current balance update", e);
            return ResponseEntity.status(500).body(Map.of(
                    "status", "error",
                    "message", "Error during current balance update: " + e.getMessage()
            ));
        }
    }

    /**
     * Manually trigger the cycle reminder email for all users whose cycle ends tomorrow.
     * Normally runs at 09:00 every day.
     *
     * POST /api/admin/scheduler/run-cycle-reminder-emails
     */
    @PostMapping("/run-cycle-reminder-emails")
    public ResponseEntity<?> runCycleReminderEmails() {
        logger.warn("Admin manually triggered cycle reminder emails");

        if (!reminderEmailService.isMailServiceAvailable()) {
            return ResponseEntity.status(503).body(Map.of(
                    "status", "error",
                    "message", "Mail service is not configured"
            ));
        }

        LocalDate today = LocalDate.now();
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
                    reminderEmailService.sendCycleReminderEmail(user.getUserId(), cycleEndDate);
                    sent++;
                }
            } catch (Exception e) {
                logger.error("Failed to send cycle reminder email to userId={}", user.getUserId(), e);
                failed++;
            }
        }

        logger.info("Admin cycle reminder emails: sent={}, failed={}", sent, failed);
        return ResponseEntity.ok(Map.of(
                "status", "success",
                "message", "Cycle reminder emails triggered",
                "sent", sent,
                "failed", failed
        ));
    }
}

