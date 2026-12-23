package com.expensetracker.api;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class InsightsApiTest extends ApiTestBase {

    static final YearMonth MAY = YearMonth.of(2026, 5);
    static final YearMonth APRIL = YearMonth.of(2026, 4);

    JsonNode insights(String user, YearMonth m) throws Exception {
        Reply r = get(user, "/api/insights?year=" + m.getYear() + "&month=" + m.getMonthValue());
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return r.body();
    }

    static List<String> names(JsonNode array, String field) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : array) out.add(n.get(field).asString());
        return out;
    }

    @Test
    void categoryChangeNeedsBothThresholds() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        int travel = category(user, "Travel");
        int fun = category(user, "Fun");
        int shopping = category(user, "Shopping");
        expense(user, "f", "1000.00", food, APRIL.atDay(5));
        expense(user, "t", "10000.00", travel, APRIL.atDay(5));
        expense(user, "u", "100.00", fun, APRIL.atDay(5));
        expense(user, "s", "2000.00", shopping, APRIL.atDay(5));
        expense(user, "f2", "1400.00", food, MAY.atDay(5));      // +40% but only 400, under 10% of 13,100
        expense(user, "t2", "13000.00", travel, MAY.atDay(5));   // +30% and 3,000
        expense(user, "u2", "300.00", fun, MAY.atDay(5));        // +200% but only 200
        expense(user, "s2", "2300.00", shopping, MAY.atDay(5));  // +15%
        JsonNode changes = insights(user, MAY).get("categoryChanges");
        assertThat(names(changes, "categoryName")).containsExactly("Travel");
        assertThat(changes.get(0).get("changePercent").asInt()).isEqualTo(30);
        assertThat(changes.get(0).get("thisMonth").decimalValue()).isEqualByComparingTo("13000");
        assertThat(changes.get(0).get("lastMonth").decimalValue()).isEqualByComparingTo("10000");

        // Under 500 still counts when it is at least 10% of last month's total
        String small = signedIn();
        int a = category(small, "A");
        int b = category(small, "B");
        expense(small, "a", "1000.00", a, APRIL.atDay(1));
        expense(small, "b", "1000.00", b, APRIL.atDay(1));
        expense(small, "a2", "1300.00", a, MAY.atDay(1));
        expense(small, "b2", "1000.00", b, MAY.atDay(1));
        assertThat(names(insights(small, MAY).get("categoryChanges"), "categoryName")).containsExactly("A");
    }

    @Test
    void atMostThreeChanges() throws Exception {
        String user = signedIn();
        for (int i = 1; i <= 5; i++) {
            int c = category(user, "C" + i);
            expense(user, "last" + i, "1000.00", c, APRIL.atDay(2));
            expense(user, "now" + i, (1000 + i * 1000) + ".00", c, MAY.atDay(2));
        }
        JsonNode body = insights(user, MAY);
        assertThat(names(body.get("categoryChanges"), "categoryName")).containsExactly("C5", "C4", "C3");
        assertThat(body.get("totalThisMonth").decimalValue()).isEqualByComparingTo("20000");
        assertThat(body.get("totalLastMonth").decimalValue()).isEqualByComparingTo("5000");
    }

    @Test
    void topMerchantsGroupByKey() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        expense(user, "UPI-SWIGGY-1@ybl", "300.00", food, MAY.atDay(3));
        expense(user, "UPI-SWIGGY-2@okaxis", "200.00", food, MAY.atDay(4));
        expense(user, "Zomato order", "400.00", food, MAY.atDay(5));
        expense(user, "12345", "50.00", food, MAY.atDay(6));
        expense(user, "UPI-SWIGGY-3@ybl", "999.00", food, APRIL.atDay(6));
        JsonNode body = insights(user, MAY);
        JsonNode merchants = body.get("topMerchants");
        assertThat(names(merchants, "name")).containsExactly("SWIGGY", "ZOMATO", "12345");
        assertThat(merchants.get(0).get("total").decimalValue()).isEqualByComparingTo("500");
        assertThat(merchants.get(0).get("count").asInt()).isEqualTo(2);
        assertThat(body.get("biggestExpense").get("name").asString()).isEqualTo("Zomato order");
        assertThat(body.get("subscriptionsMonthly").decimalValue()).isEqualByComparingTo("0");
        assertThat(body.get("budgetsAtRisk")).isEmpty();
    }

    @Test
    void yearReviewTotals() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        int travel = category(user, "Travel");
        expense(user, "Lunch", "100.00", food, LocalDate.of(2025, 1, 10));
        expense(user, "Train", "200.00", travel, LocalDate.of(2025, 3, 10));
        expense(user, "Flight", "300.00", travel, LocalDate.of(2025, 12, 31));
        expense(user, "Next year", "999.00", food, LocalDate.of(2026, 1, 1));
        Reply tagged = put(user, "/api/expense/update", Map.of("userId", user,
                "expensesId", expense(user, "Hotel", "400.00", travel, LocalDate.of(2025, 6, 1)), "tags", List.of("Goa trip")));
        assertThat(tagged.status()).isEqualTo(200);
        post(user, "/api/income/add", Map.of("userId", user, "amount", "2000.00", "receivedDate", "2025-02-01",
                "month", "February", "year", 2025));

        Reply r = get(user, "/api/insights/year/2025");
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        JsonNode y = r.body();
        assertThat(y.get("totalSpent").decimalValue()).isEqualByComparingTo("1000");
        assertThat(y.get("totalIncome").decimalValue()).isEqualByComparingTo("2000");
        assertThat(y.get("savedPercent").decimalValue()).isEqualByComparingTo("50");
        assertThat(y.get("expenseCount").asInt()).isEqualTo(4);
        assertThat(y.get("monthly")).hasSize(12);
        assertThat(y.get("monthly").get(0).decimalValue()).isEqualByComparingTo("100");
        assertThat(y.get("monthly").get(11).decimalValue()).isEqualByComparingTo("300");
        assertThat(names(y.get("categories"), "categoryName")).containsExactly("Travel", "Food");
        assertThat(y.get("biggestExpense").get("name").asString()).isEqualTo("Hotel");
        assertThat(names(y.get("topTags"), "name")).containsExactly("Goa trip");
    }

    @Test
    void currentYearOnlyFromDecember() throws Exception {
        String user = signedIn();
        clock.set(LocalDate.of(2026, 11, 30));
        assertThat(get(user, "/api/insights/year/2026").status()).isEqualTo(400);
        assertThat(get(user, "/api/insights/year/2027").status()).isEqualTo(400);
        assertThat(get(user, "/api/insights/year/2025").status()).isEqualTo(200);
        clock.set(LocalDate.of(2026, 12, 1));
        assertThat(get(user, "/api/insights/year/2026").status()).isEqualTo(200);
    }
}
