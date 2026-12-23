package com.expensetracker.api;

import com.expensetracker.service.BankStatementImportService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CategoryRulesApiTest extends ApiTestBase {

    @Autowired
    BankStatementImportService imports;

    @Test
    void createListMatchDelete() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        Reply created = post(user, "/api/category-rules", Map.of("keyword", " swiggy ", "categoryId", food));
        assertThat(created.status()).as(created.text()).isEqualTo(201);
        assertThat(created.body().get("keyword").asString()).isEqualTo("SWIGGY");
        assertThat(created.body().get("categoryName").asString()).isEqualTo("Food");

        assertThat(get(user, "/api/category-rules").body()).hasSize(1);
        assertThat(get(user, "/api/category-rules/match?name=UPI-Swiggy-991").body().get("categoryId").asInt()).isEqualTo(food);
        assertThat(get(user, "/api/category-rules/match?name=Cinema").body().get("categoryId").isNull()).isTrue();

        assertThat(post(user, "/api/category-rules", Map.of("keyword", "SWIGGY", "categoryId", food)).status()).isEqualTo(400);
        assertThat(delete(user, "/api/category-rules/" + created.body().get("id").asInt()).status()).isEqualTo(204);
        assertThat(get(user, "/api/category-rules").body()).isEmpty();
    }

    @Test
    void longestKeywordWins() throws Exception {
        String user = signedIn();
        int shopping = category(user, "Shopping");
        int groceries = category(user, "Groceries");
        post(user, "/api/category-rules", Map.of("keyword", "AMAZON", "categoryId", shopping));
        post(user, "/api/category-rules", Map.of("keyword", "AMAZON FRESH", "categoryId", groceries));
        assertThat(get(user, "/api/category-rules/match?name=POS%20AMAZON%20FRESH%20BLR").body().get("categoryId").asInt())
                .isEqualTo(groceries);
        assertThat(get(user, "/api/category-rules/match?name=AMAZON%20PAY").body().get("categoryId").asInt()).isEqualTo(shopping);
    }

    @Test
    void changingCategoryLearnsARule() throws Exception {
        String user = signedIn();
        int house = category(user, "House Expenses");
        int food = category(user, "Food");
        LocalDate day = LocalDate.of(2026, 11, 3);
        int id = expense(user, "UPI-SWIGGY-12345@ybl", "320.00", house, day);

        Reply updated = put(user, "/api/expense/update", Map.of("userId", user, "expensesId", id, "userExpenseCategoryId", food));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body().get("status").asString()).isEqualTo("success");
        JsonNode learned = updated.body().get("learnedRule");
        assertThat(learned.get("keyword").asString()).isEqualTo("SWIGGY");
        assertThat(learned.get("categoryId").asInt()).isEqualTo(food);
        assertThat(learned.get("learned").asBoolean()).isTrue();
        assertThat(learned.get("previousCategoryId").isNull()).isTrue();

        // Changing the amount only learns nothing
        Reply amountOnly = put(user, "/api/expense/update", Map.of("userId", user, "expensesId", id, "expenseAmount", "330.00"));
        assertThat(amountOnly.body().has("learnedRule")).isFalse();

        // The import now uses the rule, falling back to the old choice when nothing matches
        assertThat(imports.categoryFor(user, "UPI-SWIGGY-777@okaxis", house)).isEqualTo(food);
        assertThat(imports.categoryFor(user, "ATM WDL 1234", house)).isEqualTo(house);
    }

    @Test
    void noRuleFromUnusableNames() throws Exception {
        String user = signedIn();
        int a = category(user, "A cat");
        int b = category(user, "B cat");
        int id = expense(user, "12345", "10.00", a, LocalDate.of(2026, 11, 4));
        Reply updated = put(user, "/api/expense/update", Map.of("userId", user, "expensesId", id, "userExpenseCategoryId", b));
        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body().has("learnedRule")).isFalse();
    }

    @Test
    void limitIs200() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        for (int i = 0; i < 200; i++) {
            assertThat(post(user, "/api/category-rules", Map.of("keyword", "SHOP" + i, "categoryId", food)).status()).isEqualTo(201);
        }
        Reply over = post(user, "/api/category-rules", Map.of("keyword", "ONE MORE", "categoryId", food));
        assertThat(over.status()).isEqualTo(400);
        assertThat(over.text()).contains("200");
    }

    @Test
    void otherUsersItemsAreNotFound() throws Exception {
        String owner = signedIn();
        String stranger = signedIn();
        int food = category(owner, "Food");
        int strangersCategory = category(stranger, "Mine");
        int rule = post(owner, "/api/category-rules", Map.of("keyword", "SWIGGY", "categoryId", food)).body().get("id").asInt();

        assertThat(post(stranger, "/api/category-rules", Map.of("keyword", "UBER", "categoryId", food)).status()).isEqualTo(404);
        assertThat(put(stranger, "/api/category-rules/" + rule, Map.of("keyword", "X1", "categoryId", strangersCategory)).status()).isEqualTo(404);
        assertThat(delete(stranger, "/api/category-rules/" + rule).status()).isEqualTo(404);
        assertThat(get(stranger, "/api/category-rules/match?name=SWIGGY").body().get("categoryId").isNull()).isTrue();
        assertThat(get(owner, "/api/category-rules").body()).hasSize(1);
    }
}
