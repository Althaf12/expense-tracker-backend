package com.expensetracker.api;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The rows behind the analytics page. */
class AnalyticsRecordsApiTest extends ApiTestBase {

    static final LocalDate MAY_1 = LocalDate.of(2026, 5, 1);
    static final LocalDate MAY_31 = LocalDate.of(2026, 5, 31);

    JsonNode records(String user, LocalDate start, LocalDate end) throws Exception {
        Reply r = get(user, "/api/analytics/records?start=" + start + "&end=" + end);
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return r.body();
    }

    void income(String user, String source, String amount, String date, String month) throws Exception {
        Reply r = post(user, "/api/income/add", Map.of("userId", user, "source", source, "amount", amount,
                "receivedDate", date, "month", month, "year", 2026));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    void preference(String user, String incomeMonth) throws Exception {
        Reply r = post(user, "/api/user/preferences", Map.of("userId", user, "incomeMonth", incomeMonth));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    static List<String> values(JsonNode array, String field) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : array) out.add(n.get(field).asString());
        return out;
    }

    @Test
    void expensesAreNetOfCompletedAdjustmentsAndNewestFirst() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        int id = expense(user, "UPI-SWIGGY-1@ybl", "500.00", food, MAY_1);
        expense(user, "12", "80.00", food, MAY_31);
        expense(user, "April", "10.00", food, MAY_1.minusDays(1));
        expense(user, "June", "10.00", food, MAY_31.plusDays(1));
        for (String[] a : new String[][]{{"120.00", "COMPLETED"}, {"30.00", "COMPLETED"}, {"50.00", "PENDING"}}) {
            // the refund arrives in June and still lowers the May expense
            Reply r = post(user, "/api/expense-adjustment", Map.of("expensesId", id, "userId", user, "adjustmentType", "REFUND",
                    "adjustmentAmount", a[0], "adjustmentDate", "2026-06-02", "status", a[1]));
            assertThat(r.status()).as(r.text()).isLessThan(300);
        }

        JsonNode body = records(user, MAY_1, MAY_31);
        JsonNode rows = body.get("expenses");
        assertThat(values(rows, "date")).containsExactly("2026-05-31", "2026-05-01");
        assertThat(rows.get(1).get("id").asInt()).isEqualTo(id);
        assertThat(rows.get(1).get("amount").decimalValue()).isEqualByComparingTo("350.00");
        assertThat(rows.get(1).get("merchant").asString()).isEqualTo("SWIGGY");
        assertThat(rows.get(1).get("category").asString()).isEqualTo("Food");
        assertThat(rows.get(0).has("merchant")).isFalse();
        assertThat(body.get("truncated").asBoolean()).isFalse();
    }

    @Test
    void incomeFollowsTheIncomeMonthPreference() throws Exception {
        String user = signedIn();
        income(user, "March", "1.00", "2026-03-31", "March");
        income(user, "April", "2.00", "2026-04-01", "April");
        income(user, "May", "3.00", "2026-05-20", "May");

        preference(user, "P");
        JsonNode previous = records(user, MAY_1, MAY_31);
        assertThat(previous.get("incomeMonthPreference").asString()).isEqualTo("P");
        assertThat(values(previous.get("incomes"), "source")).containsExactlyInAnyOrder("April", "May");

        preference(user, "C");
        JsonNode current = records(user, MAY_1, MAY_31);
        assertThat(current.get("incomeMonthPreference").asString()).isEqualTo("C");
        assertThat(values(current.get("incomes"), "source")).containsExactly("May");
    }

    @Test
    void onlyTheSignedInUsersRows() throws Exception {
        String owner = signedIn();
        expense(owner, "Lunch", "100.00", category(owner, "Food"), MAY_1);
        income(owner, "Salary", "100.00", "2026-05-02", "May");
        String other = signedIn();
        JsonNode body = records(other, MAY_1, MAY_31);
        assertThat(body.get("expenses")).isEmpty();
        assertThat(body.get("incomes")).isEmpty();
        assertThat(get(other, "/api/analytics/records?start=2026-05-01&end=2026-05-31&userId=" + owner).text()).doesNotContain("Lunch");
        assertThat(get(null, "/api/analytics/records?start=2026-05-01&end=2026-05-31").status()).isIn(401, 403);
    }

    @Test
    void badRangesAreRefused() throws Exception {
        String user = signedIn();
        assertThat(get(user, "/api/analytics/records?start=2026-05-02&end=2026-05-01").status()).isEqualTo(400);
        assertThat(get(user, "/api/analytics/records?start=2010-01-01&end=2026-05-01").status()).isEqualTo(400);
        assertThat(get(user, "/api/analytics/records?start=2015-06-01&end=2026-05-31").status()).isEqualTo(200);
    }
}
