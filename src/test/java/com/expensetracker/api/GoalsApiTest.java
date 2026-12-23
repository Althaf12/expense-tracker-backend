package com.expensetracker.api;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GoalsApiTest extends ApiTestBase {

    static final LocalDate TODAY = LocalDate.now();

    int goal(String user, String name, String target, LocalDate date) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("name", name, "targetAmount", target));
        if (date != null) body.put("targetDate", date.toString());
        Reply r = post(user, "/api/goals", body);
        assertThat(r.status()).as(r.text()).isEqualTo(201);
        return r.body().get("id").asInt();
    }

    Reply contribute(String user, int goal, String amount) throws Exception {
        return post(user, "/api/goals/" + goal + "/contributions", Map.of("amount", amount, "date", TODAY.toString(), "note", "Salary"));
    }

    @Test
    void progressAndPerMonth() throws Exception {
        String user = signedIn();
        // Five months left, counting this one
        int bike = goal(user, "Bike", "80000", TODAY.plusMonths(4));
        Reply after = contribute(user, bike, "30000");
        assertThat(after.status()).as(after.text()).isEqualTo(201);
        JsonNode g = after.body();
        assertThat(g.get("saved").decimalValue()).isEqualByComparingTo("30000");
        assertThat(g.get("reached").asBoolean()).isFalse();
        assertThat(g.get("perMonthNeeded").decimalValue()).isEqualByComparingTo("10000");
        assertThat(g.get("contributions")).hasSize(1);
        assertThat(g.get("contributions").get(0).get("note").asString()).isEqualTo("Salary");

        int noDate = goal(user, "Someday", "5000", null);
        Reply list = get(user, "/api/goals");
        assertThat(list.body()).hasSize(2);
        for (JsonNode i : list.body()) {
            if (i.get("id").asInt() == noDate) assertThat(i.get("perMonthNeeded").isNull()).isTrue();
        }

        assertThat(put(user, "/api/goals/" + bike, Map.of("name", "Royal Enfield", "targetAmount", "90000",
                "targetDate", TODAY.plusMonths(5).toString())).body().get("perMonthNeeded").decimalValue()).isEqualByComparingTo("10000");
        assertThat(post(user, "/api/goals", Map.of("name", "Zero", "targetAmount", "0")).status()).isEqualTo(400);
    }

    @Test
    void withdrawalCannotGoBelowZero() throws Exception {
        String user = signedIn();
        int g = goal(user, "Trip", "20000", null);
        int first = contribute(user, g, "1000").body().get("contributions").get(0).get("id").asInt();
        assertThat(contribute(user, g, "-1500").status()).isEqualTo(400);
        assertThat(contribute(user, g, "0").status()).isEqualTo(400);
        assertThat(contribute(user, g, "-400").body().get("saved").decimalValue()).isEqualByComparingTo("600");
        // Removing the deposit would leave the withdrawal on its own
        assertThat(delete(user, "/api/goals/" + g + "/contributions/" + first).status()).isEqualTo(400);
    }

    @Test
    void reached() throws Exception {
        String user = signedIn();
        int g = goal(user, "Phone", "1000", TODAY.plusMonths(2));
        JsonNode done = contribute(user, g, "1000").body();
        assertThat(done.get("reached").asBoolean()).isTrue();
        assertThat(done.get("perMonthNeeded").isNull()).isTrue();
        int c = done.get("contributions").get(0).get("id").asInt();
        Reply undone = delete(user, "/api/goals/" + g + "/contributions/" + c);
        assertThat(undone.status()).isEqualTo(200);
        assertThat(undone.body().get("saved").decimalValue()).isEqualByComparingTo("0");
        assertThat(delete(user, "/api/goals/" + g).status()).isEqualTo(204);
        assertThat(get(user, "/api/goals").body()).isEmpty();
    }

    @Test
    void otherUsersItemsAreNotFound() throws Exception {
        String owner = signedIn();
        String stranger = signedIn();
        int g = goal(owner, "Bike", "80000", null);
        int c = contribute(owner, g, "500").body().get("contributions").get(0).get("id").asInt();
        assertThat(put(stranger, "/api/goals/" + g, Map.of("name", "Mine", "targetAmount", "1")).status()).isEqualTo(404);
        assertThat(contribute(stranger, g, "100").status()).isEqualTo(404);
        assertThat(delete(stranger, "/api/goals/" + g + "/contributions/" + c).status()).isEqualTo(404);
        assertThat(delete(stranger, "/api/goals/" + g).status()).isEqualTo(404);
        assertThat(get(stranger, "/api/goals").body()).isEmpty();
        // a contribution of another goal is not found through this one
        int other = goal(owner, "Other", "100", null);
        assertThat(delete(owner, "/api/goals/" + other + "/contributions/" + c).status()).isEqualTo(404);
        assertThat(get(owner, "/api/goals").body()).hasSize(2);
    }
}
