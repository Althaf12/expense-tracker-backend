package com.expensetracker.api;

import com.expensetracker.TestClock;
import com.expensetracker.TestDatabase;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The whole application on a throwaway MariaDB, called over HTTP. Never the shared database.
 * Every API test class shares this one database and Spring context.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ApiTestBase.Clocks.class)
abstract class ApiTestBase {

    static final String SECRET = "test-only-secret-that-is-long-enough-for-hmac-signing!!";
    private static final String DATABASE_URL = TestDatabase.start();
    static final JsonMapper JSON = JsonMapper.builder().build();
    final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

    @TestConfiguration
    static class Clocks {
        @Bean
        @Primary
        TestClock testClock() {
            return new TestClock();
        }
    }

    @Autowired
    TestClock clock;

    @AfterEach
    void realTimeAgain() {
        clock.reset();
    }

    /** Budget emails are only recorded, never sent, in every API test. */
    @MockitoBean
    com.expensetracker.service.BudgetEmailService budgetEmails;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> DATABASE_URL);
        registry.add("spring.datasource.username", () -> "root");
        registry.add("spring.datasource.password", () -> "");
        registry.add("jwt.secret", () -> SECRET);
        registry.add("spring.cloud.vault.enabled", () -> false);
        registry.add("spring.mail.host", () -> "localhost");
        registry.add("spring.mail.port", () -> "1");
        registry.add("spring.mail.username", () -> "test@example.com");
        registry.add("app.cors.allowed-origins", () -> "http://app.test");
        registry.add("app.cookie.domain", () -> "");
        registry.add("app.cookie.secure", () -> false);
        registry.add("app.bank-statement.encryption-key", () -> "test-only-bank-statement-key-0123456789");
        registry.add("app.recurring.enabled", () -> false);
    }

    record Reply(int status, JsonNode body, String text, HttpResponse<byte[]> raw) {}

    Reply call(String userId, String method, String path, Object body) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        if (userId != null) b.header("Cookie", "access_token=" + token(userId));
        return reply(http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray()));
    }

    Reply reply(HttpResponse<byte[]> r) {
        String text = new String(r.body(), StandardCharsets.UTF_8);
        JsonNode json = null;
        String contentType = r.headers().firstValue("Content-Type").orElse("");
        if (r.body().length > 0 && contentType.contains("json")) json = JSON.readTree(text);
        return new Reply(r.statusCode(), json, text, r);
    }

    Reply get(String user, String path) throws Exception { return call(user, "GET", path, null); }
    Reply post(String user, String path, Object body) throws Exception { return call(user, "POST", path, body); }
    Reply put(String user, String path, Object body) throws Exception { return call(user, "PUT", path, body); }
    Reply delete(String user, String path) throws Exception { return call(user, "DELETE", path, null); }

    static String token(String userId) {
        return Jwts.builder().subject(userId).claim("type", "access").claim("email", userId + "@example.com")
                .expiration(new Date(System.currentTimeMillis() + 600_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8))).compact();
    }

    /** A user who has opened the app once (POST /api/user), as the frontend does on sign-in. */
    String signedIn() throws Exception {
        String user = UUID.randomUUID().toString();
        Reply r = post(user, "/api/user", Map.of("userId", user, "email", user + "@example.com"));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return user;
    }

    /** Creates a category through the existing endpoints and returns its id. */
    int category(String user, String name) throws Exception {
        Reply r = post(user, "/api/user-expense-category/" + user, Map.of("userExpenseCategoryName", name, "status", "A"));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        Reply id = post(user, "/api/user-expense-category/" + user + "/id", Map.of("userExpenseCategoryName", name));
        return id.body().get("userExpenseCategoryId").asInt();
    }

    /** Adds an expense through the existing endpoint and returns its id (found through the month list). */
    int expense(String user, String name, String amount, int categoryId, LocalDate date) throws Exception {
        Reply r = post(user, "/api/expense/add", Map.of("userId", user, "expenseName", name,
                "expenseAmount", amount, "userExpenseCategoryId", categoryId, "expenseDate", date.toString()));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        Reply list = post(user, "/api/expense/month", Map.of("userId", user, "year", date.getYear(),
                "month", date.getMonthValue(), "size", 100, "sortBy", "expensesId", "sortDir", "DESC"));
        for (JsonNode e : list.body().get("content")) {
            if (name.equals(e.get("expenseName").asString())) return e.get("expensesId").asInt();
        }
        throw new AssertionError("expense not listed: " + list.text());
    }

    /** The expense as the month list returns it. */
    JsonNode listed(String user, int expenseId, LocalDate date) throws Exception {
        Reply list = post(user, "/api/expense/month", Map.of("userId", user, "year", date.getYear(),
                "month", date.getMonthValue(), "size", 100));
        for (JsonNode e : list.body().get("content")) {
            if (e.get("expensesId").asInt() == expenseId) return e;
        }
        return null;
    }
}
