package com.expensetracker.api;

import com.expensetracker.service.UserExpensesEstimatesService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/** What the job on the 1st copies from next month's estimates into planned expenses. */
class EstimatesCopyApiTest extends ApiTestBase {

    @Autowired
    UserExpensesEstimatesService estimates;

    /** "Credit Card" comes with the default categories; it is only created when it does not. */
    private int cards(String user) throws Exception {
        for (JsonNode c : get(user, "/api/user-expense-category/" + user).body()) {
            if ("Credit Card".equals(c.get("userExpenseCategoryName").asString())) return c.get("userExpenseCategoryId").asInt();
        }
        return category(user, "Credit Card");
    }

    private void card(String user, String name, Object amount) throws Exception {
        Reply r = post(user, "/api/user-credit-card-estimates/" + user, Map.of("cardName", name, "amount", amount));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    private void estimate(String user, String name, int category, Object amount) throws Exception {
        Reply r = post(user, "/api/user-expenses-estimates/" + user,
                Map.of("userExpenseName", name, "userExpenseCategoryId", category, "amount", amount, "status", "A"));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    private void planned(String user, String name, int category, Object amount) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("userExpenseName", name, "userExpenseCategoryId", category,
                "amount", amount, "paid", "N", "status", "A"));
        Reply r = post(user, "/api/user-expenses/" + user, body);
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    private Map<String, Double> plans(String user) throws Exception {
        Map<String, Double> out = new TreeMap<>();
        for (JsonNode p : get(user, "/api/user-expenses/" + user).body()) {
            if ("Credit Card".equals(p.get("userExpenseCategoryName").asString())) {
                assertThat(out.put(p.get("userExpenseName").asString(), p.get("amount").asDouble())).isNull();
            }
        }
        return out;
    }

    private int cardEstimates(String user) throws Exception {
        return get(user, "/api/user-credit-card-estimates/" + user).body().size();
    }

    @Test
    void cardsWhoseNamesDifferOnlyInCapitalsAreCopiedSeparately() throws Exception {
        String user = signedIn();
        planned(user, "HDFC", cards(user), 15127);
        card(user, "Hdfc", 34406);
        card(user, "HDFC", 20000);
        card(user, "HDFC", 6932);
        estimates.syncAllUsersEstimatesToUserExpenses();
        assertThat(plans(user)).isEqualTo(Map.of("HDFC", 26932.0, "Hdfc", 34406.0));
        assertThat(cardEstimates(user)).isZero();

        // The next month finds both again instead of failing on the two names
        card(user, "Hdfc", 100);
        card(user, "HDFC", 200);
        estimates.syncAllUsersEstimatesToUserExpenses();
        assertThat(plans(user)).isEqualTo(Map.of("HDFC", 200.0, "Hdfc", 100.0));
    }

    @Test
    void anExpenseEstimateInTheCreditCardCategoryIsCopiedToo() throws Exception {
        String user = signedIn();
        int cards = cards(user);
        estimate(user, "Hdfc", cards, 34406);
        estimate(user, "ICICI", cards, 1000);
        card(user, "HDFC", 26932);
        card(user, "ICICI", 500);
        estimates.syncAllUsersEstimatesToUserExpenses();
        assertThat(plans(user)).isEqualTo(Map.of("Hdfc", 34406.0, "HDFC", 26932.0, "ICICI", 1500.0));
    }

    @Test
    void cardEstimatesThatCannotBeCopiedAreKept() throws Exception {
        String user = signedIn();
        String other = signedIn();
        int cards = cards(user);
        assertThat(delete(user, "/api/user-expense-category/" + user + "/" + cards).status()).isEqualTo(200);
        card(user, "HDFC", 100);
        cards(other);
        card(other, "HDFC", 200);
        estimates.syncAllUsersEstimatesToUserExpenses();
        assertThat(cardEstimates(user)).isEqualTo(1);
        assertThat(cardEstimates(other)).isZero();
    }

    @Test
    void copyingTheSameAmountsAgainStillEmptiesTheCardEstimates() throws Exception {
        String user = signedIn();
        planned(user, "HDFC", cards(user), 100);
        card(user, "HDFC", 100);
        estimates.syncEstimatesForUser(user);
        assertThat(plans(user)).isEqualTo(Map.of("HDFC", 100.0));
        assertThat(cardEstimates(user)).isZero();
    }

    @Test
    void otherCapitalsThanLastMonthKeepTheSamePlan_andCardsWithoutEstimatesGo() throws Exception {
        String user = signedIn();
        int cards = cards(user);
        planned(user, "HDFC", cards, 100);
        planned(user, "ICICI", cards, 50);
        card(user, "Hdfc", 300);
        estimates.syncEstimatesForUser(user);
        assertThat(plans(user)).isEqualTo(Map.of("Hdfc", 300.0));
    }

    @Test
    void expenseEstimatesUpdateTheirOwnCategoryOnly() throws Exception {
        String user = signedIn();
        int house = category(user, "House " + user.substring(0, 8));
        int food = category(user, "Food " + user.substring(0, 8));
        planned(user, "Milk", house, 1);
        planned(user, "Old", house, 2);
        planned(user, "Lunch", food, 3);
        estimate(user, "Milk", house, 6000);
        estimate(user, "Rent", house, 9);
        estimates.syncEstimatesForUser(user);
        Map<String, Double> all = new TreeMap<>();
        for (JsonNode p : get(user, "/api/user-expenses/" + user).body()) all.put(p.get("userExpenseName").asString(), p.get("amount").asDouble());
        assertThat(all).isEqualTo(Map.of("Milk", 6000.0, "Rent", 9.0, "Lunch", 3.0));
    }

    @Test
    void aNewBillIsNotPaidYetEvenWhenLastMonthsWas() throws Exception {
        String user = signedIn();
        planned(user, "HDFC", cards(user), 15127);
        JsonNode before = get(user, "/api/user-expenses/" + user).body().get(0);
        Reply paid = put(user, "/api/user-expenses/" + user + "/" + before.get("userExpensesId").asInt(), Map.of("paid", "Y"));
        assertThat(paid.status()).as(paid.text()).isEqualTo(200);
        card(user, "HDFC", 39541);
        estimates.syncEstimatesForUser(user);
        assertThat(get(user, "/api/user-expenses/" + user).body().get(0).get("paid").asString()).isEqualTo("N");
    }

    private java.util.List<String> copied(String user) throws Exception {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (JsonNode c : get(user, "/api/user-credit-card-estimates/" + user + "/copied").body()) {
            out.add(c.get("cardName").asString() + " " + c.get("amount").asInt() + " " + c.get("copiedOn").asString());
        }
        return out;
    }

    @Test
    void copiedCardEstimatesCanBeViewedUntilTheNextMonthIsCopied() throws Exception {
        String user = signedIn();
        int cards = cards(user);
        clock.set(LocalDate.of(2027, 1, 1));
        card(user, "HDFC", 100);
        int id = get(user, "/api/user-credit-card-estimates/" + user).body().get(0).get("userCreditCardEstimatesId").asInt();
        assertThat(copied(user)).isEmpty();
        estimates.syncAllUsersEstimatesToUserExpenses();
        assertThat(cardEstimates(user)).isZero();
        assertThat(copied(user)).containsExactly("HDFC 100 2027-01-01");
        // For viewing only, and only by their owner
        assertThat(delete(user, "/api/user-credit-card-estimates/" + user + "/" + id).status()).isEqualTo(404);
        assertThat(put(user, "/api/user-credit-card-estimates/" + user + "/" + id, Map.of("amount", 5)).status()).isEqualTo(404);
        assertThat(get(signedIn(), "/api/user-credit-card-estimates/" + user + "/copied").status()).isEqualTo(403);

        // February's replace January's, and January's are not counted again
        card(user, "ICICI", 7);
        clock.set(LocalDate.of(2027, 2, 1));
        estimates.syncAllUsersEstimatesToUserExpenses();
        assertThat(copied(user)).containsExactly("ICICI 7 2027-02-01");
        assertThat(plans(user)).isEqualTo(Map.of("ICICI", 7.0));

        // They go in March even when nothing new was added
        clock.set(LocalDate.of(2027, 3, 1));
        estimates.syncAllUsersEstimatesToUserExpenses();
        assertThat(copied(user)).isEmpty();
    }
}
