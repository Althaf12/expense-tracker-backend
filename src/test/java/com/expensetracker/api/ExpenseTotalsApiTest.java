package com.expensetracker.api;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** "Total (all pages)" comes from the list response, so it follows every filter, not only the dates. */
class ExpenseTotalsApiTest extends ApiTestBase {

    int add(String user, String name, String amount, int categoryId, LocalDate date, List<String> tags) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("userId", user, "expenseName", name, "expenseAmount", amount,
                "userExpenseCategoryId", categoryId, "expenseDate", date.toString(), "tags", tags));
        Reply r = post(user, "/api/expense/add", body);
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return r.body().get("expensesId").asInt();
    }

    Reply month(String user, LocalDate day, Map<String, Object> filter) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("userId", user, "year", day.getYear(), "month", day.getMonthValue(), "size", 10));
        body.putAll(filter);
        Reply r = post(user, "/api/expense/month", body);
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return r;
    }

    @Test
    void totalCoversEveryMatchingRowNetOfCompletedRefunds() throws Exception {
        String user = signedIn();
        int travel = category(user, "Travel");
        int food = category(user, "Food");
        LocalDate day = LocalDate.of(2026, 10, 2);
        int first = 0;
        for (int i = 0; i < 12; i++) {
            int id = add(user, "Trip " + i, "100.00", travel, day, List.of("Trip"));
            if (i == 0) first = id;
        }
        add(user, "Dinner", "999.00", food, day, List.of());
        post(user, "/api/expense-adjustment", Map.of("expensesId", first, "userId", user, "adjustmentType", "REFUND",
                "adjustmentAmount", "30.00", "adjustmentDate", day.toString(), "status", "COMPLETED"));
        post(user, "/api/expense-adjustment", Map.of("expensesId", first, "userId", user, "adjustmentType", "REFUND",
                "adjustmentAmount", "20.00", "adjustmentDate", day.toString(), "status", "PENDING"));

        Reply tagged = month(user, day, Map.of("filterTag", "trip"));
        assertThat(tagged.body().get("totalPages").asInt()).isEqualTo(2);
        assertThat(tagged.body().get("totalAmount").decimalValue()).isEqualByComparingTo("1170.00");

        Reply named = month(user, day, Map.of("filterName", "dinner"));
        assertThat(named.body().get("totalAmount").decimalValue()).isEqualByComparingTo("999.00");

        Reply all = month(user, day, Map.of());
        assertThat(all.body().get("totalAmount").decimalValue()).isEqualByComparingTo("2169.00");

        Reply none = month(user, day, Map.of("filterTag", "nothing"));
        assertThat(none.body().get("totalAmount").decimalValue()).isEqualByComparingTo("0");

        // the month total (Home page, unfiltered list) counts refunds the same way
        Reply monthTotal = post(user, "/api/expense/total/month", Map.of("userId", user, "year", day.getYear(), "month", day.getMonthValue()));
        assertThat(monthTotal.status()).as(monthTotal.text()).isEqualTo(200);
        assertThat(monthTotal.body().get("totalAmount").decimalValue()).isEqualByComparingTo("2169.00");
    }

    @Test
    void deletingAnExpenseDeletesItsAdjustmentsToo() throws Exception {
        String user = signedIn();
        LocalDate today = LocalDate.now();
        int food = category(user, "Food");
        int id = add(user, "Returned", "100.00", food, today, List.of());
        int kept = add(user, "Kept", "50.00", food, today, List.of());
        for (Object[] a : new Object[][]{{id, "COMPLETED"}, {id, "PENDING"}, {kept, "COMPLETED"}}) {
            Reply r = post(user, "/api/expense-adjustment", Map.of("expensesId", a[0], "userId", user, "adjustmentType", "REFUND",
                    "adjustmentAmount", "10.00", "adjustmentDate", today.toString(), "status", a[1]));
            assertThat(r.status()).as(r.text()).isLessThan(300);
        }

        String stranger = signedIn();
        assertThat(post(stranger, "/api/expense/delete", Map.of("userId", stranger, "expensesId", id)).status()).isEqualTo(404);
        assertThat(get(user, "/api/expense-adjustment/expense/" + user + "/" + id).body()).hasSize(2);

        Reply deleted = post(user, "/api/expense/delete", Map.of("userId", user, "expensesId", id));
        assertThat(deleted.status()).as(deleted.text()).isEqualTo(200);
        assertThat(month(user, today, Map.of()).body().get("content")).singleElement()
                .satisfies(e -> assertThat(e.get("expensesId").asInt()).isEqualTo(kept));
        assertThat(get(user, "/api/expense-adjustment/expense/" + user + "/" + kept).body()).hasSize(1);
        // 0 + no income - (50 - 10): nothing of the deleted refund is left in the balance
        assertThat(get(user, "/api/user/" + user + "/current-balance").body().get("currentClosingBalance").decimalValue())
                .isEqualByComparingTo("-40.00");
    }

    @Test
    void adjustmentsComeLatestFirst() throws Exception {
        String user = signedIn();
        int id = add(user, "Shoes", "100.00", category(user, "Shopping"), LocalDate.of(2026, 10, 1), List.of());
        List<Integer> added = new java.util.ArrayList<>();
        for (int day : new int[]{5, 20, 1, 20}) {
            Reply r = post(user, "/api/expense-adjustment", Map.of("expensesId", id, "userId", user, "adjustmentType", "REFUND",
                    "adjustmentAmount", "1.00", "adjustmentDate", LocalDate.of(2026, 10, day).toString(), "status", "COMPLETED"));
            assertThat(r.status()).as(r.text()).isLessThan(300);
            added.add(r.body().get("expenseAdjustmentsId").asInt());
        }
        List<Integer> latestFirst = List.of(added.get(3), added.get(1), added.get(0), added.get(2));
        Reply all = get(user, "/api/expense-adjustment/user/" + user + "?page=0&size=10");
        assertThat(ids(all.body().get("content"))).isEqualTo(latestFirst);
        assertThat(ids(get(user, "/api/expense-adjustment/expense/" + user + "/" + id).body())).isEqualTo(latestFirst);
        Reply range = post(user, "/api/expense-adjustment/range?page=0&size=10",
                Map.of("userId", user, "startDate", "2026-10-02", "endDate", "2026-10-31"));
        assertThat(ids(range.body().get("content"))).isEqualTo(latestFirst.subList(0, 3));
    }

    private static List<Integer> ids(tools.jackson.databind.JsonNode rows) {
        List<Integer> out = new java.util.ArrayList<>();
        for (var row : rows) out.add(row.get("expenseAdjustmentsId").asInt());
        return out;
    }
}
