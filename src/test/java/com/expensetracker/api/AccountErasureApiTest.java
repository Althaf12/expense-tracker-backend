package com.expensetracker.api;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.expensetracker.scheduler.ReminderEmailScheduler;
import com.expensetracker.service.ReminderEmailService;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AccountErasureApiTest extends ApiTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    com.expensetracker.repository.UserRepository users;

    /** A row in every table that belongs to a user. */
    private void fill(String user) throws Exception {
        int cat = category(user, "Things " + user.substring(0, 8));
        int spent = expense(user, "Lamp", "40.00", cat, LocalDate.now());
        jdbc.update("INSERT INTO expense_adjustments (expenses_id, user_id, adjustment_type, adjustment_amount, adjustment_date, status, created_at)"
                + " VALUES (?, ?, 'REFUND', 5, CURRENT_DATE, 'COMPLETED', NOW())", spent, user);
        jdbc.update("INSERT INTO expense_receipts (expenses_id, user_id, content_type, size_bytes, data) VALUES (?, ?, 'image/png', 1, 'x')", spent, user);
        jdbc.update("INSERT INTO expense_warranties (expenses_id, user_id, product, end_date) VALUES (?, ?, 'Lamp', CURRENT_DATE)", spent, user);
        jdbc.update("INSERT INTO tags (user_id, name) VALUES (?, 'home')", user);
        jdbc.update("INSERT INTO expense_tags SELECT ?, tag_id FROM tags WHERE user_id = ?", spent, user);
        jdbc.update("INSERT INTO budgets (user_id, user_expense_category_id, amount) VALUES (?, ?, 100)", user, cat);
        jdbc.update("INSERT INTO budget_alerts (budget_id, alert_year, alert_month, threshold)"
                + " SELECT budget_id, 2026, 1, 80 FROM budgets WHERE user_id = ?", user);
        jdbc.update("INSERT INTO recurring_expenses (user_id, name, amount, user_expense_category_id, frequency, day_of_month, start_date)"
                + " VALUES (?, 'Rent', 10, ?, 'MONTHLY', 1, CURRENT_DATE)", user, cat);
        jdbc.update("INSERT INTO recurring_postings (recurring_id, occurrence_date, expenses_id)"
                + " SELECT recurring_id, CURRENT_DATE, ? FROM recurring_expenses WHERE user_id = ?", spent, user);
        jdbc.update("INSERT INTO category_rules (user_id, keyword, user_expense_category_id) VALUES (?, 'lamp', ?)", user, cat);
        jdbc.update("INSERT INTO savings_goals (user_id, name, target_amount) VALUES (?, 'Trip', 100)", user);
        jdbc.update("INSERT INTO goal_contributions (goal_id, amount, contribution_date)"
                + " SELECT goal_id, 1, CURRENT_DATE FROM savings_goals WHERE user_id = ?", user);
        for (String t : List.of("income", "income_estimates")) {
            jdbc.update("INSERT INTO " + t + " (user_id, amount, received_date, last_update_tmstp, month, year)"
                    + " VALUES (?, 1, CURRENT_DATE, NOW(), 'January', 2026)", user);
        }
        jdbc.update("INSERT INTO user_credit_card_estimates (user_id, card_name) VALUES (?, 'Card')", user);
        jdbc.update("INSERT INTO user_expenses (user_id, user_expense_category_id, status) VALUES (?, ?, 'A')", user, cat);
        jdbc.update("INSERT INTO user_expenses_estimates (user_id, user_expense_category_id, status) VALUES (?, ?, 'A')", user, cat);
        jdbc.update("INSERT INTO monthly_balance (user_id, year, month) VALUES (?, 2026, 1)", user);
    }

    @Test
    void eraseRemovesEveryRowOfThatUserAndNobodyElses() throws Exception {
        fill(signedIn());
        Map<String, Long> before = rows();
        String leaving = signedIn();
        fill(leaving);
        Map<String, Long> filled = rows();
        for (String table : before.keySet()) {
            // The two templates new users are copied from belong to nobody
            if (List.of("expense_category", "planned_expenses").contains(table)) continue;
            assertThat(filled.get(table)).as(table + " is part of this test").isGreaterThan(before.get(table));
        }

        account("erase", leaving, 204);
        assertThat(rows()).isEqualTo(before);
        assertThat(get(leaving, "/api/user/" + leaving).status()).as("not served from a cache").isEqualTo(404);
        account("erase", leaving, 204);
        assertThat(rows()).isEqualTo(before);
    }

    @Test
    void aClosingAccountGetsNoEmailsUntilItIsKept() throws Exception {
        String user = signedIn();
        ReminderEmailService mail = mock(ReminderEmailService.class);
        when(mail.isMailServiceAvailable()).thenReturn(true);
        ReminderEmailScheduler job = new ReminderEmailScheduler(mail, users);

        account("pause", user, 204);
        post(user, "/api/user", Map.of("userId", user, "email", user + "@example.com"));
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE user_id = ?", String.class, user))
                .as("a tab left open does not undo it").isEqualTo("CLOSING");
        job.sendMonthEndReminders();
        verify(mail, never()).sendCycleReminderEmail(eq(user + "@example.com"), any());

        account("resume", user, 204);
        job.sendMonthEndReminders();
        verify(mail).sendCycleReminderEmail(eq(user + "@example.com"), any());
    }

    @Test
    void onlyAuthsOwnTokenForThatActionWorks() throws Exception {
        String user = signedIn();
        Map<String, Long> before = rows();
        assertThat(account("erase", null)).isEqualTo(401);
        assertThat(account("erase", "nonsense")).isEqualTo(401);
        assertThat(account("erase", serviceToken(user, "access", "erase"))).as("a sign-in token").isEqualTo(401);
        assertThat(account("erase", serviceToken(user, "account_service", "pause"))).as("a token to pause").isEqualTo(401);
        assertThat(rows()).isEqualTo(before);
    }

    @Test
    void theOldPartialDeleteIsGone() throws Exception {
        String user = signedIn();
        assertThat(delete(user, "/api/user/" + user).status()).isEqualTo(405);
        assertThat(get(user, "/api/user/" + user).status()).isEqualTo(200);
    }

    /** How many rows each table has, so a leftover anywhere shows, also in tables added later. */
    private Map<String, Long> rows() {
        Map<String, Long> out = new TreeMap<>();
        for (String t : jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()"
                + " AND table_type = 'BASE TABLE' AND table_name <> 'flyway_schema_history'", String.class)) {
            out.put(t, jdbc.queryForObject("SELECT COUNT(*) FROM `" + t + "`", Long.class));
        }
        return out;
    }

    private static String serviceToken(String userId, String type, String action) {
        return Jwts.builder().subject(userId).claim("type", type).claim("action", action)
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private int account(String path, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/internal/account/" + path))
                .POST(HttpRequest.BodyPublishers.noBody());
        if (token != null) b.header("Authorization", "Bearer " + token);
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString()).statusCode();
    }

    private void account(String action, String userId, int expected) throws Exception {
        assertThat(account(action, serviceToken(userId, "account_service", action))).isEqualTo(expected);
    }
}
