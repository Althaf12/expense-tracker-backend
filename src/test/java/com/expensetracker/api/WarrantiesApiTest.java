package com.expensetracker.api;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WarrantiesApiTest extends ApiTestBase {

    static final LocalDate BOUGHT = LocalDate.of(2026, 10, 5);

    Reply add(String user, int expenseId, String product, String endDate) throws Exception {
        return post(user, "/api/expenses/" + expenseId + "/warranties", Map.of("product", product, "endDate", endDate));
    }

    static List<String> products(JsonNode list) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : list) out.add(n.get("product").asString());
        return out;
    }

    @Test
    void addListChangeDelete() throws Exception {
        String user = signedIn();
        int home = category(user, "Home");
        int kitchen = expense(user, "Croma bill", "52000.00", home, BOUGHT);
        int phone = expense(user, "Phone", "30000.00", home, BOUGHT.plusDays(1));

        Reply fridge = add(user, kitchen, "  Fridge   compressor ", "2036-10-05");
        assertThat(fridge.status()).as(fridge.text()).isEqualTo(201);
        assertThat(fridge.body().get("product").asString()).isEqualTo("Fridge compressor");
        assertThat(fridge.body().get("endDate").asString()).isEqualTo("2036-10-05");
        add(user, kitchen, "Mixer", "2028-10-05");
        // no product: the expense's own name
        assertThat(add(user, phone, " ", "2027-10-06").body().get("product").asString()).isEqualTo("Phone");

        JsonNode all = get(user, "/api/warranties").body();
        assertThat(products(all)).as("soonest to end first").containsExactly("Phone", "Mixer", "Fridge compressor");
        assertThat(all.get(1).get("expenseId").asInt()).isEqualTo(kitchen);
        assertThat(all.get(1).get("expenseName").asString()).isEqualTo("Croma bill");
        assertThat(all.get(1).get("purchaseDate").asString()).isEqualTo("2026-10-05");
        assertThat(all.get(1).get("attachmentCount").asInt()).isZero();
        assertThat(products(get(user, "/api/expenses/" + kitchen + "/warranties").body())).containsExactly("Mixer", "Fridge compressor");
        assertThat(listed(user, kitchen, BOUGHT).get("warrantyCount").asInt()).isEqualTo(2);

        int id = fridge.body().get("id").asInt();
        Reply changed = put(user, "/api/warranties/" + id, Map.of("product", "Fridge", "endDate", "2027-10-05"));
        assertThat(changed.status()).as(changed.text()).isEqualTo(200);
        assertThat(products(get(user, "/api/warranties").body())).containsExactly("Fridge", "Phone", "Mixer");

        assertThat(delete(user, "/api/warranties/" + id).status()).isEqualTo(204);
        assertThat(delete(user, "/api/warranties/" + id).status()).isEqualTo(404);
        assertThat(listed(user, kitchen, BOUGHT).get("warrantyCount").asInt()).isEqualTo(1);
    }

    @Test
    void impossibleWarrantiesAreRefused() throws Exception {
        String user = signedIn();
        int id = expense(user, "Phone", "30000.00", category(user, "Home"), BOUGHT);
        assertThat(post(user, "/api/expenses/" + id + "/warranties", Map.of("product", "Phone")).status()).isEqualTo(400);
        assertThat(add(user, id, "Phone", "2026-10-04").status()).as("before it was bought").isEqualTo(400);
        assertThat(add(user, id, "Phone", "2026-10-05").status()).as("the day it was bought").isEqualTo(201);
        assertThat(add(user, id, "Phone", "2207-10-05").status()).as("a mistyped year").isEqualTo(400);
        assertThat(add(user, id, "x".repeat(101), "2027-10-05").status()).isEqualTo(400);
        for (int i = 0; i < 9; i++) assertThat(add(user, id, "P" + i, "2027-10-05").status()).isEqualTo(201);
        assertThat(add(user, id, "Eleventh", "2027-10-05").status()).isEqualTo(400);
    }

    @Test
    void deletingTheExpenseDeletesItsWarranties() throws Exception {
        String user = signedIn();
        int id = expense(user, "Phone", "30000.00", category(user, "Home"), BOUGHT);
        add(user, id, "Phone", "2027-10-05");
        assertThat(post(user, "/api/expense/delete", Map.of("userId", user, "expensesId", id)).status()).isEqualTo(200);
        assertThat(get(user, "/api/warranties").body()).isEmpty();
    }

    @Test
    void otherUsersWarrantiesAreNotFound() throws Exception {
        String owner = signedIn();
        String stranger = signedIn();
        int id = expense(owner, "Phone", "30000.00", category(owner, "Home"), BOUGHT);
        int warranty = add(owner, id, "Phone", "2027-10-05").body().get("id").asInt();
        assertThat(add(stranger, id, "Mine", "2027-10-05").status()).isEqualTo(404);
        assertThat(get(stranger, "/api/expenses/" + id + "/warranties").status()).isEqualTo(404);
        assertThat(put(stranger, "/api/warranties/" + warranty, Map.of("product", "Mine", "endDate", "2027-10-05")).status()).isEqualTo(404);
        assertThat(delete(stranger, "/api/warranties/" + warranty).status()).isEqualTo(404);
        assertThat(get(stranger, "/api/warranties").body()).isEmpty();
        assertThat(products(get(owner, "/api/warranties").body())).containsExactly("Phone");
    }
}
