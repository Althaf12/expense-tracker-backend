package com.expensetracker.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Closing an Eternivity account: no emails while it is closing, then everything of the user's goes. */
@Service
public class AccountService {

    /** users.status while the account waits to be erased. */
    public static final String CLOSING = "CLOSING";

    private static final Logger logger = LoggerFactory.getLogger(AccountService.class);

    private final JdbcTemplate jdbc;

    public AccountService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    @CacheEvict(cacheNames = "users", allEntries = true)
    public void pause(String userId) {
        jdbc.update("UPDATE users SET status = ? WHERE user_id = ?", CLOSING, userId);
    }

    @Transactional
    @CacheEvict(cacheNames = "users", allEntries = true)
    public void resume(String userId) {
        jdbc.update("UPDATE users SET status = 'ACTIVE' WHERE user_id = ? AND status = ?", userId, CLOSING);
    }

    /**
     * Removes every row of the user's, or none. Tables made after V1 (budgets, tags, receipts, goals...)
     * follow their parent through ON DELETE CASCADE; the older ones have plain foreign keys, so they are
     * emptied here, children first. A new table with a user_id must do one or the other.
     */
    @Transactional
    @CacheEvict(cacheNames = {"users", "incomes", "expenses", "userExpenseCategories", "userExpenses", "monthlyBalances"},
            allEntries = true)
    public void erase(String userId) {
        for (String table : new String[]{"expense_adjustments", "expense_receipts", "expense_warranties", "expenses", "user_expenses",
                "user_expenses_estimates", "user_credit_card_estimates", "income", "income_estimates",
                "monthly_balance", "user_preferences", "user_expense_category", "users"}) {
            jdbc.update("DELETE FROM " + table + " WHERE user_id = ?", userId);
        }
        logger.info("Erased everything of user {}", userId);
    }
}
