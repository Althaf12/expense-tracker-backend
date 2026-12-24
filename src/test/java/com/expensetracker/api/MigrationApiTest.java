package com.expensetracker.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MigrationApiTest extends ApiTestBase {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void v2AppliesOnTopOfV1() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()", String.class);
        assertThat(tables).contains("budgets", "budget_alerts", "recurring_expenses", "recurring_postings",
                "category_rules", "tags", "expense_tags", "expense_receipts", "savings_goals", "goal_contributions");
        // the existing tables are still there
        assertThat(tables).contains("expenses", "user_expense_category", "users", "user_preferences");
    }

    @Test
    void v3IndexesExpensesByUserThenDate() {
        List<String> columns = jdbc.queryForList(
                "SELECT column_name FROM information_schema.statistics WHERE table_schema = DATABASE() "
                        + "AND table_name = 'expenses' AND index_name = 'expenses_user_date' ORDER BY seq_in_index", String.class);
        assertThat(columns).containsExactly("user_id", "expense_date");
    }

    @Test
    void budgetEmailDefaultsToYAndCanBeTurnedOff() throws Exception {
        String user = signedIn();
        assertThat(get(user, "/api/user/preferences/" + user).body().get("budgetEmail").asString()).isEqualTo("Y");

        Reply off = post(user, "/api/user/preferences", Map.of("userId", user, "budgetEmail", "N"));
        assertThat(off.status()).as(off.text()).isEqualTo(200);
        Reply after = get(user, "/api/user/preferences/" + user);
        assertThat(after.body().get("budgetEmail").asString()).isEqualTo("N");
        // other preferences untouched
        assertThat(after.body().get("currencyCode").asString()).isEqualTo("INR");

        assertThat(post(user, "/api/user/preferences", Map.of("userId", user, "budgetEmail", "X")).status()).isEqualTo(400);
    }
}
