package com.expensetracker.api;

import com.expensetracker.repository.RecurringPostingRepository;
import com.expensetracker.service.RecurringService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RecurringApiTest extends ApiTestBase {

    @Autowired
    RecurringService recurring;
    @Autowired
    RecurringPostingRepository postings;

    static final LocalDate TODAY = LocalDate.now();

    int rule(String user, Map<String, Object> fields) throws Exception {
        Reply r = post(user, "/api/recurring", fields);
        assertThat(r.status()).as(r.text()).isEqualTo(201);
        return r.body().get("id").asInt();
    }

    Map<String, Object> weekly(int categoryId, String name) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("amount", "100.00");
        m.put("categoryId", categoryId);
        m.put("frequency", "WEEKLY");
        m.put("dayOfWeek", TODAY.getDayOfWeek().getValue());
        m.put("startDate", TODAY.toString());
        return m;
    }

    /** Expenses with this name over the whole range, by date. */
    List<JsonNode> posted(String user, String name, LocalDate from, LocalDate to) throws Exception {
        Reply r = post(user, "/api/expense/range", Map.of("userId", user, "start", from.toString(), "end", to.toString(),
                "size", 100, "sortBy", "expenseDate", "sortDir", "ASC"));
        List<JsonNode> out = new ArrayList<>();
        for (JsonNode e : r.body().get("content")) if (name.equals(e.get("expenseName").asString())) out.add(e);
        return out;
    }

    @Test
    void postsOnceEvenIfRunTwice() throws Exception {
        String user = signedIn();
        int cat = category(user, "Subscriptions");
        rule(user, weekly(cat, "Gym"));
        recurring.postDue(TODAY.plusDays(14));
        recurring.postDue(TODAY.plusDays(14));
        List<JsonNode> gym = posted(user, "Gym", TODAY, TODAY.plusDays(14));
        assertThat(gym).hasSize(3);
        assertThat(gym.get(0).get("expenseDate").asString()).isEqualTo(TODAY.toString());
        assertThat(gym.get(0).get("recurring").asBoolean()).isTrue();
        assertThat(gym.get(0).get("userExpenseCategoryName").asString()).isEqualTo("Subscriptions");
        assertThat(gym.get(0).get("expenseAmount").decimalValue()).isEqualByComparingTo("100");
    }

    @Test
    void neverBackfillsBeforeCreation() throws Exception {
        String user = signedIn();
        int cat = category(user, "Bills");
        Map<String, Object> m = weekly(cat, "Old rent");
        m.put("startDate", TODAY.minusDays(60).toString());
        rule(user, m);
        recurring.postDue(TODAY);
        List<JsonNode> rent = posted(user, "Old rent", TODAY.minusDays(60), TODAY);
        assertThat(rent).hasSize(1);
        assertThat(rent.get(0).get("expenseDate").asString()).isEqualTo(TODAY.toString());
    }

    @Test
    void catchesUpMissedDays() throws Exception {
        String user = signedIn();
        int cat = category(user, "Bills");
        rule(user, weekly(cat, "Paper"));
        recurring.postDue(TODAY.plusDays(21));
        assertThat(posted(user, "Paper", TODAY, TODAY.plusDays(21))).hasSize(4);
    }

    @Test
    void endDateStopsPosting() throws Exception {
        String user = signedIn();
        int cat = category(user, "Bills");
        Map<String, Object> m = weekly(cat, "Course");
        m.put("endDate", TODAY.plusDays(10).toString());
        rule(user, m);
        recurring.postDue(TODAY.plusDays(30));
        assertThat(posted(user, "Course", TODAY, TODAY.plusDays(30))).hasSize(2);

        Map<String, Object> bad = weekly(cat, "Backwards");
        bad.put("endDate", TODAY.minusDays(1).toString());
        assertThat(post(user, "/api/recurring", bad).status()).isEqualTo(400);
    }

    @Test
    void pausedDoesNotPost() throws Exception {
        String user = signedIn();
        int cat = category(user, "Bills");
        Map<String, Object> m = weekly(cat, "Paused");
        int id = rule(user, m);
        m.put("active", false);
        assertThat(put(user, "/api/recurring/" + id, m).status()).isEqualTo(200);
        recurring.postDue(TODAY.plusDays(7));
        assertThat(posted(user, "Paused", TODAY, TODAY.plusDays(7))).isEmpty();
    }

    @Test
    void deletingPostedExpenseDoesNotRepost() throws Exception {
        String user = signedIn();
        int cat = category(user, "Bills");
        int id = rule(user, weekly(cat, "Netflix"));
        recurring.postDue(TODAY);
        int expenseId = posted(user, "Netflix", TODAY, TODAY).get(0).get("expensesId").asInt();
        assertThat(post(user, "/api/expense/delete", Map.of("userId", user, "expensesId", expenseId)).status()).isEqualTo(200);
        recurring.postDue(TODAY);
        assertThat(posted(user, "Netflix", TODAY, TODAY)).isEmpty();
        assertThat(postings.findAll().stream().filter(p -> p.getRecurringId() == id).toList())
                .singleElement().satisfies(p -> assertThat(p.getExpensesId()).isNull());

        // deleting the rule keeps what it posted
        recurring.postDue(TODAY.plusDays(7));
        assertThat(delete(user, "/api/recurring/" + id).status()).isEqualTo(204);
        assertThat(posted(user, "Netflix", TODAY, TODAY.plusDays(7))).hasSize(1);
    }

    @Test
    void monthlyTotal() throws Exception {
        String user = signedIn();
        int cat = category(user, "Subscriptions");
        rule(user, Map.of("name", "Music", "amount", "499.00", "categoryId", cat, "frequency", "MONTHLY",
                "dayOfMonth", 31, "startDate", TODAY.toString()));
        rule(user, weekly(cat, "Milk"));
        rule(user, Map.of("name", "Domain", "amount", "1200.00", "categoryId", cat, "frequency", "YEARLY",
                "dayOfMonth", 29, "monthOfYear", 2, "startDate", TODAY.toString()));
        Map<String, Object> paused = weekly(cat, "Paused");
        paused.put("active", false);
        rule(user, paused);

        Reply list = get(user, "/api/recurring");
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.body().get("items")).hasSize(4);
        assertThat(list.body().get("monthlyTotal").decimalValue()).isEqualByComparingTo("1032.33");
        for (JsonNode i : list.body().get("items")) {
            if ("Milk".equals(i.get("name").asString())) {
                assertThat(i.get("monthlyAmount").decimalValue()).isEqualByComparingTo("433.33");
                assertThat(i.get("categoryName").asString()).isEqualTo("Subscriptions");
                assertThat(i.get("nextDate").asString()).isEqualTo(TODAY.toString());
            }
        }

        assertThat(post(user, "/api/recurring", Map.of("name", "No day", "amount", "1.00", "categoryId", cat,
                "frequency", "MONTHLY", "startDate", TODAY.toString())).status()).isEqualTo(400);
        assertThat(post(user, "/api/recurring", Map.of("name", "Feb 30", "amount", "1.00", "categoryId", cat,
                "frequency", "YEARLY", "dayOfMonth", 30, "monthOfYear", 2, "startDate", TODAY.toString())).status()).isEqualTo(400);
    }

    @Test
    void otherUsersItemsAreNotFound() throws Exception {
        String owner = signedIn();
        String stranger = signedIn();
        int cat = category(owner, "Bills");
        int id = rule(owner, weekly(cat, "Rent"));
        assertThat(post(stranger, "/api/recurring", weekly(cat, "Sneaky")).status()).isEqualTo(404);
        assertThat(put(stranger, "/api/recurring/" + id, weekly(category(stranger, "Mine"), "Mine")).status()).isEqualTo(404);
        assertThat(delete(stranger, "/api/recurring/" + id).status()).isEqualTo(404);
        assertThat(get(stranger, "/api/recurring").body().get("items")).isEmpty();
        assertThat(get(owner, "/api/recurring").body().get("items")).hasSize(1);
    }

    Map<String, Object> emi(int categoryId, String name, int day, Integer left) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("amount", "25000.00");
        m.put("categoryId", categoryId);
        m.put("frequency", "MONTHLY");
        m.put("dayOfMonth", day);
        m.put("startDate", "2027-03-01");
        m.put("type", "EMI");
        m.put("paymentsLeft", left);
        return m;
    }

    JsonNode only(String user) throws Exception {
        JsonNode items = get(user, "/api/recurring").body().get("items");
        assertThat(items).hasSize(1);
        return items.get(0);
    }

    @Test
    void emisLeftCountDownAndThenStop() throws Exception {
        clock.set(LocalDate.of(2027, 3, 10));
        String user = signedIn();
        int cat = category(user, "Loans");
        rule(user, emi(cat, "Home loan", 5, 3));
        JsonNode loan = only(user);
        assertThat(loan.get("type").asString()).isEqualTo("EMI");
        assertThat(loan.get("paymentsLeft").asInt()).isEqualTo(3);
        assertThat(loan.get("nextDate").asString()).isEqualTo("2027-04-05");
        assertThat(loan.get("endDate").asString()).isEqualTo("2027-06-05");

        clock.set(LocalDate.of(2027, 4, 5));
        assertThat(only(user).get("paymentsLeft").asInt()).isEqualTo(3);
        recurring.postDue(LocalDate.of(2027, 4, 5));
        assertThat(only(user).get("paymentsLeft").asInt()).isEqualTo(2);

        // saving it again on the day it was paid does not add or lose one
        int id = only(user).get("id").asInt();
        assertThat(put(user, "/api/recurring/" + id, emi(cat, "Home loan", 5, 2)).body().get("endDate").asString()).isEqualTo("2027-06-05");

        clock.set(LocalDate.of(2027, 8, 1));
        recurring.postDue(LocalDate.of(2027, 8, 1));
        assertThat(posted(user, "Home loan", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 8, 1))).hasSize(3);
        JsonNode paid = only(user);
        assertThat(paid.get("paymentsLeft").asInt()).isZero();
        assertThat(paid.get("nextDate").isNull()).isTrue();
        assertThat(paid.get("nextMonthDates")).isEmpty();
        assertThat(get(user, "/api/recurring").body().get("monthlyTotal").decimalValue()).isEqualByComparingTo("0");
    }

    @Test
    void pausingKeepsTheEmisLeft() throws Exception {
        clock.set(LocalDate.of(2027, 3, 10));
        String user = signedIn();
        int cat = category(user, "Loans");
        Map<String, Object> m = emi(cat, "Car loan", 5, 4);
        int id = rule(user, m);
        m.put("active", false);
        put(user, "/api/recurring/" + id, m);
        clock.set(LocalDate.of(2027, 6, 10));
        assertThat(only(user).get("paymentsLeft").asInt()).isEqualTo(4);
        assertThat(only(user).get("nextMonthDates")).isEmpty();
        m.put("active", true);
        assertThat(put(user, "/api/recurring/" + id, m).body().get("endDate").asString()).isEqualTo("2027-10-05");
    }

    @Test
    void nextMonthDatesFollowTheSchedule() throws Exception {
        clock.set(LocalDate.of(2026, 12, 26));
        String user = signedIn();
        int cat = category(user, "Bills");
        Map<String, Object> m = new HashMap<>(Map.of("name", "Milk", "amount", "100.00", "categoryId", cat,
                "frequency", "WEEKLY", "dayOfWeek", 5, "startDate", "2026-12-01"));
        int id = rule(user, m);
        assertThat(only(user).get("nextMonthDates")).hasSize(5);
        assertThat(only(user).get("nextMonthDates").get(0).asString()).isEqualTo("2027-01-01");
        assertThat(only(user).get("type").asString()).isEqualTo("OTHER");
        assertThat(only(user).get("paymentsLeft").isNull()).isTrue();

        m.remove("dayOfWeek");
        m.putAll(Map.of("frequency", "YEARLY", "dayOfMonth", 14, "monthOfYear", 2, "type", "SUBSCRIPTION"));
        put(user, "/api/recurring/" + id, m);
        assertThat(only(user).get("nextMonthDates")).isEmpty();
        clock.set(LocalDate.of(2027, 1, 2));
        assertThat(only(user).get("nextMonthDates")).hasSize(1);

        // an older app does not send the type: it stays
        m.remove("type");
        assertThat(put(user, "/api/recurring/" + id, m).body().get("type").asString()).isEqualTo("SUBSCRIPTION");
    }

    @Test
    void emisLeftMustBeAPlausibleNumber() throws Exception {
        String user = signedIn();
        int cat = category(user, "Loans");
        assertThat(post(user, "/api/recurring", emi(cat, "None", 5, 0)).status()).isEqualTo(400);
        assertThat(post(user, "/api/recurring", emi(cat, "Too many", 5, 601)).status()).isEqualTo(400);
    }

    @Test
    void payingOnTheDueDayAddsItOnce() throws Exception {
        clock.set(LocalDate.of(2027, 2, 1));
        LocalDate due = LocalDate.of(2027, 2, 1);
        String user = signedIn();
        int cat = category(user, "Bills");
        int id = rule(user, emi(cat, "Phone", 1, 3));
        Map<String, Object> m = emi(cat, "Phone", 1, 3);
        m.put("startDate", "2027-02-01");
        assertThat(put(user, "/api/recurring/" + id, m).status()).isEqualTo(200);
        assertThat(only(user).get("nextDate").asString()).isEqualTo("2027-02-01");

        // the catch-up runs leave today's alone
        recurring.postDue(due.minusDays(1));
        assertThat(posted(user, "Phone", due, due)).isEmpty();

        Reply paid = post(user, "/api/recurring/" + id + "/pay", Map.of());
        assertThat(paid.status()).as(paid.text()).isEqualTo(200);
        assertThat(paid.body().get("nextDate").asString()).isEqualTo("2027-03-01");
        assertThat(paid.body().get("paymentsLeft").asInt()).isEqualTo(2);
        assertThat(paid.body().get("categoryName").asString()).isEqualTo("Bills");

        // a second tap and the end of the day add nothing more
        assertThat(post(user, "/api/recurring/" + id + "/pay", Map.of()).status()).isEqualTo(200);
        recurring.postDue(due);
        assertThat(posted(user, "Phone", due, due)).singleElement()
                .satisfies(e -> assertThat(e.get("recurring").asBoolean()).isTrue());
    }

    @Test
    void onlyWhatIsDueTodayCanBePaid() throws Exception {
        clock.set(LocalDate.of(2027, 3, 10));
        String user = signedIn();
        int cat = category(user, "Bills");
        int id = rule(user, emi(cat, "Later", 11, 2));
        assertThat(post(user, "/api/recurring/" + id + "/pay", Map.of()).status()).isEqualTo(400);
        clock.set(LocalDate.of(2027, 3, 11));
        assertThat(post(signedIn(), "/api/recurring/" + id + "/pay", Map.of()).status()).isEqualTo(404);
        Map<String, Object> m = emi(cat, "Later", 11, 2);
        m.put("active", false);
        put(user, "/api/recurring/" + id, m);
        assertThat(post(user, "/api/recurring/" + id + "/pay", Map.of()).status()).isEqualTo(400);
        assertThat(posted(user, "Later", LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 31))).isEmpty();
    }
}
