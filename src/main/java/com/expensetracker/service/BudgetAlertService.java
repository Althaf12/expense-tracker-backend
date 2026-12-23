package com.expensetracker.service;

import com.expensetracker.dto.BudgetDto.BudgetItem;
import com.expensetracker.model.Budget;
import com.expensetracker.model.User;
import com.expensetracker.model.UserPreferences;
import com.expensetracker.repository.BudgetAlertRepository;
import com.expensetracker.repository.BudgetRepository;
import com.expensetracker.repository.UserPreferencesRepository;
import com.expensetracker.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * After expenses change, records each budget that first reaches 80% or 100% this month and emails about it
 * once. Runs after the change is committed, on another thread, so saving an expense never waits for mail.
 */
@Service
public class BudgetAlertService {

    private static final Logger logger = LoggerFactory.getLogger(BudgetAlertService.class);
    private static final int[] THRESHOLDS = {80, 100};

    private final BudgetService budgetService;
    private final BudgetRepository budgets;
    private final BudgetAlertRepository alerts;
    private final UserRepository users;
    private final UserPreferencesRepository preferences;
    private final BudgetEmailService emails;
    private final Clock clock;

    public BudgetAlertService(BudgetService budgetService, BudgetRepository budgets, BudgetAlertRepository alerts,
                              UserRepository users, UserPreferencesRepository preferences, BudgetEmailService emails, Clock clock) {
        this.budgetService = budgetService;
        this.budgets = budgets;
        this.alerts = alerts;
        this.users = users;
        this.preferences = preferences;
        this.emails = emails;
        this.clock = clock;
    }

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onExpensesChanged(ExpensesChangedEvent event) {
        try {
            YearMonth current = YearMonth.now(clock);
            // Only this month: editing an old expense never mails about a month that is over
            if (event.months() == null || !event.months().contains(current)) return;
            check(event.userId(), current);
        } catch (Exception e) {
            logger.warn("Budget check failed for a user: {}", e.getMessage());
        }
    }

    void check(String userId, YearMonth month) {
        Map<Integer, Budget> byCategory = new HashMap<>();
        for (Budget b : budgets.findByUserId(userId)) byCategory.put(b.getCategoryId(), b);
        if (byCategory.isEmpty()) return;

        Optional<UserPreferences> prefs = preferences.findByUserId(userId);
        boolean emailOn = prefs.map(p -> !"N".equalsIgnoreCase(p.getBudgetEmail())).orElse(true);
        String currency = prefs.map(UserPreferences::getCurrencyCode).orElse("INR");
        String email = users.findById(userId)
                .filter(u -> !AccountService.CLOSING.equals(u.getStatus())).map(User::getEmail).orElse(null);

        for (BudgetItem item : budgetService.month(userId, month).items()) {
            Budget budget = byCategory.get(item.categoryId());
            if (budget == null || item.limit() == null) continue;
            int highestNew = 0;
            for (int threshold : THRESHOLDS) {
                BigDecimal line = item.limit().multiply(BigDecimal.valueOf(threshold)).movePointLeft(2);
                if (item.spent().compareTo(line) >= 0
                        && alerts.record(budget.getBudgetId(), month.getYear(), month.getMonthValue(), threshold) == 1) {
                    highestNew = threshold;
                }
            }
            // Jumping past both lines at once sends one email, about the higher one
            if (highestNew > 0 && emailOn && email != null && !email.isBlank()) {
                emails.send(email, item.categoryName(), highestNew, month, item.spent(), item.limit(), currency);
            }
        }
    }
}
