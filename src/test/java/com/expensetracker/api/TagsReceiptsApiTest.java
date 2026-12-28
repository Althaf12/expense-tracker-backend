package com.expensetracker.api;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TagsReceiptsApiTest extends ApiTestBase {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};
    static final byte[] PDF = "%PDF-1.4 tiny".getBytes(StandardCharsets.US_ASCII);
    static final byte[] HTML = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.US_ASCII);

    Reply upload(String user, int expenseId, String fileName, String contentType, byte[] data) throws Exception {
        return upload(user, expenseId, "", fileName, contentType, data);
    }

    Reply upload(String user, int expenseId, String query, String fileName, String contentType, byte[] data) throws Exception {
        String boundary = "b" + UUID.randomUUID().toString().replace("-", "");
        byte[] head = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName
                + "\"\r\nContent-Type: " + contentType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + data.length + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        System.arraycopy(data, 0, body, head.length, data.length);
        System.arraycopy(tail, 0, body, head.length + data.length, tail.length);
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/expenses/" + expenseId + "/receipts" + query))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Cookie", "access_token=" + token(user))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        return reply(http.send(request, HttpResponse.BodyHandlers.ofByteArray()));
    }

    Reply add(String user, String name, String amount, int categoryId, LocalDate date, List<String> tags) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("userId", user, "expenseName", name, "expenseAmount", amount,
                "userExpenseCategoryId", categoryId, "expenseDate", date.toString()));
        if (tags != null) body.put("tags", tags);
        return post(user, "/api/expense/add", body);
    }

    List<Integer> idsMatching(String user, LocalDate month, Map<String, Object> filter) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("userId", user, "year", month.getYear(), "month", month.getMonthValue(), "size", 100));
        body.putAll(filter);
        Reply r = post(user, "/api/expense/month", body);
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        List<Integer> ids = new ArrayList<>();
        for (JsonNode e : r.body().get("content")) ids.add(e.get("expensesId").asInt());
        return ids;
    }

    static List<String> strings(JsonNode array) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : array) out.add(n.asString());
        return out;
    }

    @Test
    void tagsRoundTripAndFilter() throws Exception {
        String user = signedIn();
        int travel = category(user, "Travel");
        LocalDate day = LocalDate.of(2026, 10, 2);
        Reply added = add(user, "Flight", "6400.00", travel, day, List.of(" Goa   trip ", "goa trip", "Work"));
        assertThat(added.status()).as(added.text()).isEqualTo(200);
        assertThat(added.body().get("status").asString()).isEqualTo("success");
        int flight = added.body().get("expensesId").asInt();
        int taxi = add(user, "Taxi", "300.00", travel, day, null).body().get("expensesId").asInt();

        assertThat(strings(listed(user, flight, day).get("tags"))).containsExactly("Goa trip", "Work");
        assertThat(strings(listed(user, taxi, day).get("tags"))).isEmpty();
        assertThat(idsMatching(user, day, Map.of("filterTag", "GOA TRIP"))).containsExactly(flight);

        // tags left out of an update are kept; an empty list clears them
        put(user, "/api/expense/update", Map.of("userId", user, "expensesId", flight, "expenseAmount", "6500.00"));
        assertThat(strings(listed(user, flight, day).get("tags"))).containsExactly("Goa trip", "Work");
        put(user, "/api/expense/update", Map.of("userId", user, "expensesId", taxi, "tags", List.of("Goa trip")));
        assertThat(idsMatching(user, day, Map.of("filterTag", "Goa trip"))).containsExactlyInAnyOrder(flight, taxi);
        put(user, "/api/expense/update", Map.of("userId", user, "expensesId", flight, "tags", List.of()));
        assertThat(strings(listed(user, flight, day).get("tags"))).isEmpty();

        List<String> eleven = Arrays.asList("a1", "a2", "a3", "a4", "a5", "a6", "a7", "a8", "a9", "a10", "a11");
        assertThat(add(user, "Too many", "1.00", travel, day, eleven).status()).isEqualTo(400);
        assertThat(add(user, "Too long", "1.00", travel, day, List.of("x".repeat(31))).status()).isEqualTo(400);
    }

    @Test
    void tagSummaries() throws Exception {
        String user = signedIn();
        int travel = category(user, "Travel");
        add(user, "Flight", "6400.00", travel, LocalDate.of(2026, 9, 28), List.of("Goa trip"));
        add(user, "Hotel", "3600.50", travel, LocalDate.of(2026, 10, 3), List.of("Goa trip", "Work"));
        add(user, "Bus", "100.00", travel, LocalDate.of(2026, 10, 4), null);

        Reply tags = get(user, "/api/tags");
        assertThat(tags.status()).isEqualTo(200);
        assertThat(tags.body()).hasSize(2);
        JsonNode goa = tags.body().get(0);
        assertThat(goa.get("name").asString()).isEqualTo("Goa trip");
        assertThat(goa.get("count").asInt()).isEqualTo(2);
        assertThat(goa.get("total").decimalValue()).isEqualByComparingTo("10000.50");
        assertThat(goa.get("firstDate").asString()).isEqualTo("2026-09-28");
        assertThat(goa.get("lastDate").asString()).isEqualTo("2026-10-03");
        assertThat(tags.body().get(1).get("name").asString()).isEqualTo("Work");
    }

    @Test
    void receiptUploadListGetDelete() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        LocalDate day = LocalDate.of(2026, 10, 5);
        int id = expense(user, "Dinner", "1200.00", food, day);

        Reply up = upload(user, id, "bill.png", "image/png", PNG);
        assertThat(up.status()).as(up.text()).isEqualTo(201);
        assertThat(up.body().get("contentType").asString()).isEqualTo("image/png");
        assertThat(up.body().get("sizeBytes").asInt()).isEqualTo(PNG.length);
        int receipt = up.body().get("id").asInt();

        assertThat(get(user, "/api/expenses/" + id + "/receipts").body()).hasSize(1);
        assertThat(listed(user, id, day).get("receiptCount").asInt()).isEqualTo(1);

        Reply file = get(user, "/api/receipts/" + receipt);
        assertThat(file.status()).isEqualTo(200);
        assertThat(file.raw().body()).isEqualTo(PNG);
        assertThat(file.raw().headers().firstValue("Content-Type").orElse("")).startsWith("image/png");
        assertThat(file.raw().headers().firstValue("X-Content-Type-Options").orElse("")).isEqualTo("nosniff");
        assertThat(file.raw().headers().firstValue("Cache-Control").orElse("")).contains("private");

        int pdf = upload(user, id, "bill.pdf", "application/pdf", PDF).body().get("id").asInt();
        assertThat(get(user, "/api/receipts/" + pdf).raw().headers().firstValue("Content-Disposition").orElse(""))
                .startsWith("attachment");

        assertThat(delete(user, "/api/receipts/" + receipt).status()).isEqualTo(204);
        assertThat(get(user, "/api/receipts/" + receipt).status()).isEqualTo(404);
        assertThat(listed(user, id, day).get("receiptCount").asInt()).isEqualTo(1);
    }

    @Test
    void anAttachmentIsAReceiptUnlessItSaysWarranty() throws Exception {
        String user = signedIn();
        int id = expense(user, "Mixer", "4200.00", category(user, "Home"), LocalDate.of(2026, 10, 5));
        assertThat(upload(user, id, "bill.png", "image/png", PNG).body().get("kind").asString()).isEqualTo("RECEIPT");
        Reply card = upload(user, id, "?kind=WARRANTY", "card.pdf", "application/pdf", PDF);
        assertThat(card.status()).as(card.text()).isEqualTo(201);
        assertThat(card.body().get("kind").asString()).isEqualTo("WARRANTY");
        JsonNode list = get(user, "/api/expenses/" + id + "/receipts").body();
        assertThat(list.get(0).get("kind").asString()).isEqualTo("RECEIPT");
        assertThat(list.get(1).get("kind").asString()).isEqualTo("WARRANTY");
        assertThat(upload(user, id, "?kind=OTHER", "x.png", "image/png", PNG).status()).isEqualTo(400);
    }

    @Test
    void receiptContentIsCheckedNotTrusted() throws Exception {
        String user = signedIn();
        int id = expense(user, "Dinner", "1200.00", category(user, "Food"), LocalDate.of(2026, 10, 5));
        Reply html = upload(user, id, "bill.png", "image/png", HTML);
        assertThat(html.status()).isEqualTo(400);

        byte[] big = new byte[1024 * 1024 + 1];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        assertThat(upload(user, id, "big.pdf", "application/pdf", big).status()).isIn(400, 413);

        // the type stored is the one the bytes show, whatever the upload claimed
        Reply mislabelled = upload(user, id, "scan.jpg", "image/jpeg", PNG);
        assertThat(mislabelled.status()).isEqualTo(201);
        assertThat(mislabelled.body().get("contentType").asString()).isEqualTo("image/png");
    }

    @Test
    void sixthAttachmentIsRefused() throws Exception {
        String user = signedIn();
        int id = expense(user, "Dinner", "1200.00", category(user, "Food"), LocalDate.of(2026, 10, 5));
        for (int i = 0; i < 5; i++) assertThat(upload(user, id, "r.png", "image/png", PNG).status()).isEqualTo(201);
        Reply sixth = upload(user, id, "r.png", "image/png", PNG);
        assertThat(sixth.status()).isEqualTo(400);
        assertThat(sixth.text()).contains("5");
    }

    @Test
    void filterHasReceipt() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        LocalDate day = LocalDate.of(2026, 10, 6);
        int with = expense(user, "With receipt", "10.00", food, day);
        int without = expense(user, "No receipt", "20.00", food, day);
        upload(user, with, "r.png", "image/png", PNG);
        assertThat(idsMatching(user, day, Map.of("filterHasReceipt", true))).containsExactly(with);
        assertThat(idsMatching(user, day, Map.of("filterHasReceipt", false))).containsExactly(without);
        assertThat(idsMatching(user, day, Map.of())).containsExactlyInAnyOrder(with, without);
    }

    @Test
    void deleteExpenseWithTagsAndReceipt() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        LocalDate day = LocalDate.of(2026, 10, 7);
        int id = add(user, "Dinner", "900.00", food, day, List.of("Birthday")).body().get("expensesId").asInt();
        int receipt = upload(user, id, "r.png", "image/png", PNG).body().get("id").asInt();

        Reply deleted = post(user, "/api/expense/delete", Map.of("userId", user, "expensesId", id));
        assertThat(deleted.status()).as(deleted.text()).isEqualTo(200);
        assertThat(get(user, "/api/receipts/" + receipt).status()).isEqualTo(404);
        assertThat(get(user, "/api/tags").body()).isEmpty();
    }

    @Test
    void otherUsersItemsAreNotFound() throws Exception {
        String owner = signedIn();
        String stranger = signedIn();
        LocalDate day = LocalDate.of(2026, 10, 8);
        int id = add(owner, "Dinner", "900.00", category(owner, "Food"), day, List.of("Private")).body().get("expensesId").asInt();
        int receipt = upload(owner, id, "r.png", "image/png", PNG).body().get("id").asInt();

        assertThat(upload(stranger, id, "r.png", "image/png", PNG).status()).isEqualTo(404);
        assertThat(get(stranger, "/api/expenses/" + id + "/receipts").status()).isEqualTo(404);
        assertThat(get(stranger, "/api/receipts/" + receipt).status()).isEqualTo(404);
        assertThat(delete(stranger, "/api/receipts/" + receipt).status()).isEqualTo(404);
        assertThat(get(stranger, "/api/tags").body()).isEmpty();
        assertThat(put(stranger, "/api/expense/update", Map.of("userId", stranger, "expensesId", id, "tags", List.of("Mine")))
                .status()).isEqualTo(400);
        assertThat(strings(listed(owner, id, day).get("tags"))).containsExactly("Private");
        assertThat(get(owner, "/api/expenses/" + id + "/receipts").body()).hasSize(1);
    }

    @Test
    void existingResponseFieldsUnchanged() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        LocalDate day = LocalDate.of(2026, 10, 9);
        int id = expense(user, "Lunch", "250.00", food, day);
        JsonNode e = listed(user, id, day);
        assertThat(e.get("expensesId").asInt()).isEqualTo(id);
        assertThat(e.get("userId").asString()).isEqualTo(user);
        assertThat(e.get("expenseName").asString()).isEqualTo("Lunch");
        assertThat(e.get("expenseAmount").decimalValue()).isEqualByComparingTo("250");
        assertThat(e.get("userExpenseCategoryName").asString()).isEqualTo("Food");
        assertThat(e.get("netExpenseAmount").decimalValue()).isEqualByComparingTo("250");
        assertThat(e.get("totalAdjustments").decimalValue()).isEqualByComparingTo("0");
        assertThat(e.get("expenseDate").asString()).isEqualTo("2026-10-09");
        assertThat(e.get("lastUpdateTmstp").asString()).matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d");
        assertThat(e.get("tags")).isEmpty();
        assertThat(e.get("receiptCount").asInt()).isZero();
        assertThat(e.get("recurring").asBoolean()).isFalse();
    }
}
