package com.expensetracker.api;

import com.expensetracker.model.Budget;
import com.expensetracker.repository.BudgetAlertRepository;
import com.expensetracker.repository.BudgetRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

class BudgetsApiTest extends ApiTestBase {

    @Autowired
    BudgetRepository budgets;
    @Autowired
    BudgetAlertRepository alerts;

    JsonNode item(String user, YearMonth month, int categoryId) throws Exception {
        Reply r = get(user, "/api/budgets?year=" + month.getYear() + "&month=" + month.getMonthValue());
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        for (JsonNode i : r.body().get("items")) if (i.get("categoryId").asInt() == categoryId) return i;
        throw new AssertionError("no item for category " + categoryId + ": " + r.text());
    }

    long alertRows(String user, int categoryId) {
        Budget b = budgets.findByUserIdAndCategoryId(user, categoryId).orElseThrow();
        return alerts.findAll().stream().filter(a -> a.getBudgetId().equals(b.getBudgetId())).count();
    }

    @Test
    void spentIsNetOfCompletedAdjustments() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        YearMonth month = YearMonth.of(2026, 8);
        assertThat(put(user, "/api/budgets/" + food, Map.of("amount", "1000")).status()).isEqualTo(200);
        int id = expense(user, "Groceries", "600.00", food, month.atDay(3));
        expense(user, "Snacks", "100.00", food, month.atDay(4));
        expense(user, "Last month", "999.00", food, month.minusMonths(1).atDay(28));
        Reply adj = post(user, "/api/expense-adjustment", Map.of("expensesId", id, "userId", user, "adjustmentType", "REFUND",
                "adjustmentAmount", "200.00", "adjustmentDate", month.atDay(5).toString(), "status", "COMPLETED"));
        assertThat(adj.status()).as(adj.text()).isIn(200, 201);
        post(user, "/api/expense-adjustment", Map.of("expensesId", id, "userId", user, "adjustmentType", "REFUND",
                "adjustmentAmount", "50.00", "adjustmentDate", month.atDay(5).toString(), "status", "PENDING"));

        JsonNode food8 = item(user, month, food);
        assertThat(food8.get("spent").decimalValue()).isEqualByComparingTo("500");
        assertThat(food8.get("limit").decimalValue()).isEqualByComparingTo("1000");
        assertThat(food8.get("state").asString()).isEqualTo("OK");
        Reply all = get(user, "/api/budgets?year=2026&month=8");
        assertThat(all.body().get("totalLimit").decimalValue()).isEqualByComparingTo("1000");
        assertThat(all.body().get("totalSpent").decimalValue()).isEqualByComparingTo("500");
    }

    @Test
    void statesAt79_80_100() throws Exception {
        String user = signedIn();
        YearMonth month = YearMonth.of(2026, 7);
        int a = category(user, "Seventy nine");
        int b = category(user, "Eighty");
        int c = category(user, "Hundred");
        int none = category(user, "No budget");
        for (int cat : new int[]{a, b, c}) put(user, "/api/budgets/" + cat, Map.of("amount", "100.00"));
        expense(user, "a", "79.00", a, month.atDay(1));
        expense(user, "b", "80.00", b, month.atDay(1));
        expense(user, "c", "100.00", c, month.atDay(1));
        expense(user, "n", "5.00", none, month.atDay(1));
        assertThat(item(user, month, a).get("state").asString()).isEqualTo("OK");
        assertThat(item(user, month, b).get("state").asString()).isEqualTo("NEAR");
        assertThat(item(user, month, c).get("state").asString()).isEqualTo("OVER");
        JsonNode n = item(user, month, none);
        assertThat(n.get("state").asString()).isEqualTo("NONE");
        assertThat(n.get("limit").isNull()).isTrue();
        assertThat(n.get("spent").decimalValue()).isEqualByComparingTo("5");

        assertThat(put(user, "/api/budgets/" + a, Map.of("amount", "0")).status()).isEqualTo(400);
        assertThat(delete(user, "/api/budgets/" + a).status()).isEqualTo(204);
        assertThat(item(user, month, a).get("state").asString()).isEqualTo("NONE");
    }

    @Test
    void suggestionFromPlannedExpenses() throws Exception {
        String user = signedIn();
        int bills = category(user, "Bills");
        int other = category(user, "Other");
        post(user, "/api/user-expenses/" + user, Map.of("userExpenseName", "Rent", "userExpenseCategoryId", bills, "amount", "15000.00", "status", "A"));
        post(user, "/api/user-expenses/" + user, Map.of("userExpenseName", "Internet", "userExpenseCategoryId", bills, "amount", "799.00", "status", "A"));
        post(user, "/api/user-expenses/" + user, Map.of("userExpenseName", "Old gym", "userExpenseCategoryId", bills, "amount", "1200.00", "status", "I"));
        YearMonth month = YearMonth.of(2026, 6);
        assertThat(item(user, month, bills).get("suggested").decimalValue()).isEqualByComparingTo("15799");
        assertThat(item(user, month, other).get("suggested").isNull()).isTrue();
    }

    @Test
    void alertRecordedOncePerThreshold() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        LocalDate today = LocalDate.now();
        put(user, "/api/budgets/" + food, Map.of("amount", "1000"));

        expense(user, "Big shop", "850.00", food, today);
        verify(budgetEmails, timeout(5000)).send(eq(user + "@example.com"), eq("Food"), eq(80), eq(YearMonth.from(today)),
                any(BigDecimal.class), any(BigDecimal.class), anyString());
        expense(user, "Milk", "10.00", food, today);
        verify(budgetEmails, after(1000).times(1)).send(anyString(), anyString(), eq(80), any(), any(), any(), anyString());
        assertThat(alertRows(user, food)).isEqualTo(1);

        expense(user, "Dinner", "200.00", food, today);
        verify(budgetEmails, timeout(5000)).send(anyString(), eq("Food"), eq(100), any(), any(), any(), anyString());
        assertThat(alertRows(user, food)).isEqualTo(2);
    }

    @Test
    void noAlertWhenEmailOff() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        assertThat(post(user, "/api/user/preferences", Map.of("userId", user, "budgetEmail", "N")).status()).isEqualTo(200);
        put(user, "/api/budgets/" + food, Map.of("amount", "100"));
        expense(user, "Big shop", "150.00", food, LocalDate.now());
        verify(budgetEmails, after(1500).never()).send(anyString(), anyString(), any(Integer.class), any(), any(), any(), anyString());
        assertThat(alertRows(user, food)).isEqualTo(2);
    }

    @Test
    void otherUsersItemsAreNotFound() throws Exception {
        String owner = signedIn();
        String stranger = signedIn();
        int food = category(owner, "Food");
        put(owner, "/api/budgets/" + food, Map.of("amount", "500"));
        assertThat(put(stranger, "/api/budgets/" + food, Map.of("amount", "1")).status()).isEqualTo(404);
        assertThat(delete(stranger, "/api/budgets/" + food).status()).isEqualTo(404);
        Reply theirs = get(stranger, "/api/budgets?year=2026&month=12");
        for (JsonNode i : theirs.body().get("items")) assertThat(i.get("categoryId").asInt()).isNotEqualTo(food);
        assertThat(item(owner, YearMonth.of(2026, 12), food).get("limit").decimalValue()).isEqualByComparingTo("500");
    }
}
