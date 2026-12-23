package com.expensetracker.api;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** What works today keeps working: these use only the endpoints that existed before Flyway. */
class ExistingBehaviourApiTest extends ApiTestBase {

    @Test
    void newUserGetsPreferences() throws Exception {
        String user = signedIn();
        Reply prefs = get(user, "/api/user/preferences/" + user);
        assertThat(prefs.status()).isEqualTo(200);
        assertThat(prefs.body().get("currencyCode").asString()).isEqualTo("INR");
    }

    @Test
    void addListUpdateDeleteExpense() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        LocalDate day = LocalDate.of(2026, 11, 5);
        int id = expense(user, "Lunch", "250.00", food, day);

        JsonNode listed = listed(user, id, day);
        assertThat(listed.get("netExpenseAmount").decimalValue()).isEqualByComparingTo("250");
        assertThat(listed.get("userExpenseCategoryName").asString()).isEqualTo("Food");

        assertThat(put(user, "/api/expense/update", Map.of("userId", user, "expensesId", id, "expenseAmount", "300.00"))
                .status()).isEqualTo(200);
        assertThat(listed(user, id, day).get("expenseAmount").decimalValue()).isEqualByComparingTo("300");

        assertThat(post(user, "/api/expense/delete", Map.of("userId", user, "expensesId", id)).status()).isEqualTo(200);
        assertThat(listed(user, id, day)).isNull();
    }

    @Test
    void otherUsersBodyUserIdIsRefused() throws Exception {
        String user = signedIn();
        String stranger = UUID.randomUUID().toString();
        Reply r = post(user, "/api/expense/month", Map.of("userId", stranger, "year", 2026, "month", 11));
        assertThat(r.status()).isEqualTo(403);
    }
}
