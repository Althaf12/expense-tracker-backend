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
}
