package com.expensetracker.api;

import com.expensetracker.service.IncomeEstimatesService;
import com.expensetracker.service.MonthlyBalanceService;
import com.expensetracker.service.RecurringService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The two balances from salary day to the next month, and statements that overlap with what is in the app. */
class StatementImportApiTest extends ApiTestBase {

    @Autowired
    MonthlyBalanceService months;
    @Autowired
    IncomeEstimatesService estimates;
    @Autowired
    RecurringService recurring;
    @Autowired
    JdbcTemplate jdbc;

    private record Row(String day, String text, String change) {}

    private static Row row(String day, String text, String change) { return new Row(day, text, change); }

    /** A statement laid out as HDFC's: one line per transaction, then the summary. */
    private static byte[] statement(String opening, Row... rows) throws Exception {
        List<String> lines = new ArrayList<>(List.of("Date Narration Chq./Ref.No. Value Dt Withdrawal Amt. Deposit Amt. Closing Balance"));
        BigDecimal balance = new BigDecimal(opening), out = BigDecimal.ZERO, in = BigDecimal.ZERO;
        int n = 0;
        for (Row r : rows) {
            BigDecimal change = new BigDecimal(r.change());
            balance = balance.add(change);
            if (change.signum() < 0) out = out.subtract(change); else in = in.add(change);
            String d = LocalDate.parse(r.day()).format(DateTimeFormatter.ofPattern("dd/MM/yy"));
            lines.add(String.format("%s %s %016d %s %,.2f %,.2f", d, r.text(), ++n, d, change.abs(), balance));
        }
        lines.add("STATEMENT SUMMARY :-");
        lines.add("Opening Balance Dr Count Cr Count Debits Credits Closing Bal");
        lines.add(String.format("%,.2f 1 1 %,.2f %,.2f %,.2f", new BigDecimal(opening), out, in, balance));
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream c = new PDPageContentStream(doc, page)) {
                c.beginText();
                c.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 8);
                c.newLineAtOffset(20, 740);
                for (String l : lines) {
                    c.showText(l);
                    c.newLineAtOffset(0, -14);
                }
                c.endText();
            }
            doc.save(bytes);
            return bytes.toByteArray();
        }
    }

    private Reply upload(String user, String path, byte[] pdf, Map<String, String> choices) throws Exception {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        Map<String, String> fields = new java.util.LinkedHashMap<>(Map.of("userId", user));
        if (choices != null) fields.put("choices", JSON.writeValueAsString(choices));
        for (var f : fields.entrySet()) {
            body.write(("--b\r\nContent-Disposition: form-data; name=\"" + f.getKey() + "\"\r\n\r\n" + f.getValue() + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        body.write("--b\r\nContent-Disposition: form-data; name=\"file\"; filename=\"s.pdf\"\r\nContent-Type: application/pdf\r\n\r\n".getBytes());
        body.write(pdf);
        body.write("\r\n--b--\r\n".getBytes());
        HttpRequest req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/expense/import/hdfc" + path))
                .header("Content-Type", "multipart/form-data; boundary=b").header("Cookie", "access_token=" + token(user))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        Reply r = reply(http.send(req, HttpResponse.BodyHandlers.ofByteArray()));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return r;
    }

    private JsonNode preview(String user, byte[] pdf) throws Exception { return upload(user, "/preview", pdf, null).body(); }
    private JsonNode add(String user, byte[] pdf, Map<String, String> choices) throws Exception { return upload(user, "", pdf, choices).body(); }

    private static List<String> summary(JsonNode preview) {
        List<String> out = new ArrayList<>();
        for (JsonNode l : preview.get("lines")) out.add(l.get("narration").asString() + " " + l.get("status").asString());
        return out;
    }

    private void income(String user, String source, String amount, String day) throws Exception {
        LocalDate d = LocalDate.parse(day);
        Reply r = post(user, "/api/income/add", Map.of("userId", user, "source", source, "amount", amount,
                "receivedDate", day, "month", d.getMonth().toString(), "year", d.getYear()));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    private void estimate(String user, String source, String amount, String day) throws Exception {
        LocalDate d = LocalDate.parse(day);
        Reply r = post(user, "/api/income-estimates/" + user, Map.of("source", source, "amount", amount,
                "receivedDate", day, "month", d.getMonth().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH), "year", d.getYear()));
        assertThat(r.status()).as(r.text()).isLessThan(300);
    }

    /** bank / this month / kept for the next month */
    private String balances(String user) throws Exception {
        JsonNode b = get(user, "/api/user/" + user + "/current-balance").body();
        return money(b, "bankBalance") + " / " + money(b, "currentClosingBalance") + " / " + money(b, "heldIncome");
    }

    private static String money(JsonNode b, String field) {
        return b.get(field).decimalValue().setScale(0, java.math.RoundingMode.UNNECESSARY).toPlainString();
    }

    private void bank(String user, int amount) throws Exception {
        Reply r = put(user, "/api/user/" + user + "/bank-balance", Map.of("amount", amount));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    private List<String> rows(String sql, String user) {
        return jdbc.queryForList(sql, String.class, user);
    }

    @Test
    void salaryIsInTheBankOnItsDayAndInTheBudgetNextMonth() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        clock.set(LocalDate.of(2026, 1, 24));
        bank(user, 20000);
        assertThat(balances(user)).isEqualTo("20000 / 20000 / 0");

        clock.set(LocalDate.of(2026, 1, 31));
        income(user, "Salary", "100000", "2026-01-25");
        expense(user, "Rent", "8000", food, LocalDate.of(2026, 1, 31));
        assertThat(balances(user)).isEqualTo("112000 / 12000 / 100000");

        clock.set(LocalDate.of(2026, 2, 1));
        months.generateForUserAndMonth(user, YearMonth.of(2026, 1));
        assertThat(balances(user)).isEqualTo("112000 / 112000 / 0");
        // Entered after January closed
        expense(user, "Late", "3000", food, LocalDate.of(2026, 1, 30));
        assertThat(balances(user)).isEqualTo("109000 / 109000 / 0");
        assertThat(rows("SELECT closing_balance FROM monthly_balance WHERE user_id = ? AND year = 2026 AND month = 1", user)).containsExactly("12000.00");
        months.generateForUserAndMonth(user, YearMonth.of(2026, 2));
        assertThat(rows("SELECT closing_balance FROM monthly_balance WHERE user_id = ? AND year = 2026 AND month = 2", user)).containsExactly("109000.00");

        // Correcting the month that closed last moves today's balance, as before
        clock.set(LocalDate.of(2026, 3, 1));
        Reply r = put(user, "/api/monthly-balance/update", Map.of("userId", user, "year", 2026, "month", 2, "closingBalance", 109500));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        assertThat(balances(user)).isEqualTo("109500 / 109500 / 0");
    }

    @Test
    void uploadAfterTheMonthClosedContinuesFromItsClosingBalance() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        clock.set(LocalDate.of(2026, 1, 21));
        bank(user, 381);
        clock.set(LocalDate.of(2026, 2, 1));
        months.generateForUserAndMonth(user, YearMonth.of(2026, 1));
        // Typed by hand, or copied from the estimates
        income(user, "Salary", "141753", "2026-01-25");
        income(user, "Farheen Salary", "190000", "2026-01-29");
        expense(user, "Milk", "60", food, LocalDate.of(2026, 1, 26));
        expense(user, "UPI-OLD CHAI", "20", food, LocalDate.of(2026, 1, 20));

        byte[] pdf = statement("441", row("2026-01-20", "UPI-GONE", "-60"), row("2026-01-24", "NEFT CR-FEDEX", "141751"),
                row("2026-01-25", "IMPS-SHAIK FARHEEN", "140155"), row("2026-01-27", "UPI-DAIRY", "-60"),
                row("2026-01-28", "UPI-CHAI", "-20"), row("2026-01-28", "UPI-CHAI", "-20"), row("2026-02-01", "INTEREST", "308"));
        JsonNode p = preview(user, pdf);
        assertThat(p.get("startedFrom").asString()).isEqualTo("MONTH_CLOSING");
        assertThat(p.get("earlier").asInt()).isEqualTo(1);
        assertThat(summary(p)).containsExactly("NEFT CR-FEDEX CHECK", "IMPS-SHAIK FARHEEN CHECK", "UPI-DAIRY EXISTING",
                "UPI-CHAI NEW", "UPI-CHAI NEW", "INTEREST NEW");
        // A preview changes nothing
        assertThat(rows("SELECT source FROM income WHERE user_id = ? ORDER BY source", user)).containsExactly("Farheen Salary", "Salary");

        JsonNode farheen = p.get("lines").get(1);
        JsonNode option = farheen.get("options").get(0);
        assertThat(option.get("name").asString()).isEqualTo("Farheen Salary");
        JsonNode r = add(user, pdf, Map.of(farheen.get("ref").asString(), option.get("key").asString()));
        assertThat(r.get("expensesAdded").asInt()).isEqualTo(2);
        assertThat(r.get("incomesAdded").asInt()).isEqualTo(1);
        assertThat(r.get("alreadyThere").asInt()).isEqualTo(3);
        assertThat(rows("SELECT CONCAT(source, ' ', amount) FROM income WHERE user_id = ? ORDER BY income_id", user))
                .containsExactly("Salary 141751.00", "Farheen Salary 140155.00", "INTEREST 308.00");
        // Only the old chai of before the start is not the bank's
        assertThat(r.get("statementClosingBalance").decimalValue().subtract(r.get("bankBalance").decimalValue())).isEqualByComparingTo("20");
        assertThat(r.get("balanceMatchWarning").asString()).contains("2026-02-01");

        Reply set = put(user, "/api/user/" + user + "/bank-balance", Map.of("amount", r.get("statementClosingBalance"), "asOf", "2026-02-01"));
        assertThat(set.body().get("bankBalance").decimalValue()).isEqualByComparingTo(r.get("statementClosingBalance").decimalValue());

        // The same file again, then a longer one
        assertThat(preview(user, pdf).get("lines")).isEmpty();
        byte[] longer = statement("282555", row("2026-02-01", "X", "-1"), row("2026-02-02", "UPI-CHAI", "-20"));
        JsonNode next = preview(user, longer);
        assertThat(summary(next)).contains("UPI-CHAI NEW");
    }

    @Test
    void theSameFileTwiceAddsNothing() throws Exception {
        String user = signedIn();
        category(user, "Food");
        byte[] first = statement("1000", row("2026-03-02", "UPI-A", "-100"), row("2026-03-03", "UPI-A", "-100"));
        clock.set(LocalDate.of(2026, 3, 5));
        bank(user, 1000);
        // The opening balance belongs to no line, so it starts at the beginning
        assertThat(preview(user, first).get("startedFrom").asString()).isEqualTo("BEGINNING");
        assertThat(add(user, first, null).get("expensesAdded").asInt()).isEqualTo(2);
        assertThat(balances(user)).isEqualTo("800 / 800 / 0");

        JsonNode again = add(user, first, null);
        assertThat(again.get("expensesAdded").asInt()).isZero();
        byte[] longer = statement("1000", row("2026-03-02", "UPI-A", "-100"), row("2026-03-03", "UPI-A", "-100"), row("2026-03-04", "UPI-A", "-100"));
        assertThat(preview(user, longer).get("startedFrom").asString()).isEqualTo("LAST_UPLOAD");
        JsonNode r = add(user, longer, null);
        assertThat(r.get("expensesAdded").asInt()).isEqualTo(1);
        assertThat(r.get("balanceMatchWarning").isNull()).isTrue();
        assertThat(balances(user)).isEqualTo("700 / 700 / 0");
    }

    @Test
    void linesLeftOutAreNotAskedAgain() throws Exception {
        String user = signedIn();
        category(user, "Food");
        byte[] pdf = statement("1000", row("2026-03-02", "UPI-A", "-100"), row("2026-03-03", "UPI-B", "-50"));
        clock.set(LocalDate.of(2026, 3, 5));
        String ref = preview(user, pdf).get("lines").get(1).get("ref").asString();
        JsonNode r = add(user, pdf, Map.of(ref, "SKIP"));
        assertThat(r.get("skippedCount").asInt()).isEqualTo(1);
        assertThat(rows("SELECT expense_name FROM expenses WHERE user_id = ?", user)).containsExactly("UPI-A");
        assertThat(preview(user, pdf).get("lines")).isEmpty();
    }

    @Test
    void expectedSalaryThatArrivesIsNotCopiedAgainOnTheFirst() throws Exception {
        String user = signedIn();
        category(user, "Food");
        clock.set(LocalDate.of(2026, 4, 24));
        bank(user, 5000);
        estimate(user, "Salary", "100000", "2026-04-25");
        estimate(user, "Second salary", "50000", "2026-04-29");
        JsonNode before = get(user, "/api/user/" + user + "/current-balance").body();
        assertThat(before.get("expected")).hasSize(2);

        byte[] pdf = statement("5100", row("2026-04-23", "UPI-X", "-100"), row("2026-04-24", "NEFT CR-FEDEX", "99990"));
        JsonNode p = preview(user, pdf);
        assertThat(p.get("startedFrom").asString()).isEqualTo("BANK_BALANCE");
        assertThat(summary(p)).containsExactly("NEFT CR-FEDEX CHECK");
        assertThat(p.get("lines").get(0).get("options").get(0).get("kind").asString()).isEqualTo("ESTIMATE");
        add(user, pdf, null);
        assertThat(rows("SELECT CONCAT(source, ' ', amount) FROM income WHERE user_id = ?", user)).containsExactly("Salary 99990.00");
        JsonNode after = get(user, "/api/user/" + user + "/current-balance").body();
        assertThat(after.get("expected")).hasSize(1);
        assertThat(balances(user)).isEqualTo("104990 / 5000 / 99990");

        clock.set(LocalDate.of(2026, 5, 1));
        estimates.syncAllIncomeEstimatesToIncome();
        assertThat(rows("SELECT CONCAT(source, ' ', amount) FROM income WHERE user_id = ? ORDER BY income_id", user))
                .containsExactly("Salary 99990.00", "Second salary 50000.00");
        assertThat(rows("SELECT received_date FROM income_estimates WHERE user_id = ? ORDER BY received_date", user))
                .containsExactly("2026-05-25", "2026-05-29");
        assertThat(balances(user)).isEqualTo("154990 / 154990 / 0");
    }

    @Test
    void aSubscriptionInTheStatementIsNotAddedAgainOnItsDay() throws Exception {
        String user = signedIn();
        int fun = category(user, "Fun");
        clock.set(LocalDate.of(2026, 6, 1));
        Reply made = post(user, "/api/recurring", Map.of("name", "Netflix", "amount", 649, "categoryId", fun,
                "frequency", "MONTHLY", "dayOfMonth", 11, "startDate", "2026-06-01"));
        assertThat(made.status()).as(made.text()).isLessThan(300);
        clock.set(LocalDate.of(2026, 6, 10));
        bank(user, 2000);
        byte[] pdf = statement("2100", row("2026-06-09", "UPI-X", "-100"), row("2026-06-10", "ACH D- NETFLIX", "-649"));
        JsonNode p = preview(user, pdf);
        assertThat(summary(p)).containsExactly("ACH D- NETFLIX CHECK");
        add(user, pdf, null);
        recurring.postDue(LocalDate.of(2026, 6, 12));
        assertThat(rows("SELECT CONCAT(expense_name, ' ', expense_date) FROM expenses WHERE user_id = ?", user)).containsExactly("Netflix 2026-06-10");
        assertThat(get(user, "/api/recurring").body().get("items").get(0).get("nextDate").asString()).isEqualTo("2026-07-11");
    }

    @Test
    void theMigrationKeepsTheBalanceAsItWas() throws Exception {
        String user = signedIn();
        int food = category(user, "Food");
        LocalDate first = LocalDate.now().withDayOfMonth(1);
        income(user, "Old", "900", first.minusMonths(2).toString());
        income(user, "Last month", "1000", first.minusDays(1).toString());
        income(user, "This month", "500", first.toString());
        expense(user, "Lunch", "100", food, first);
        // As the version before this left it: the closing balance 381 + last month's 1000 - 100
        jdbc.update("UPDATE users SET current_closing_balance = 1281, bank_opening = 0 WHERE user_id = ?", user);
        String sql = new org.springframework.core.io.ClassPathResource("db/migration/V8__bank_balance.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.update(sql.substring(sql.indexOf("UPDATE users")).replace(";", "") + " WHERE u.user_id = ?", user);
        assertThat(balances(user)).isEqualTo("1781 / 1281 / 500");
    }

    @Test
    void onlyYourOwnBankBalance() throws Exception {
        String user = signedIn(), other = signedIn();
        assertThat(put(user, "/api/user/" + other + "/bank-balance", Map.of("amount", 1)).status()).isEqualTo(403);
        assertThat(put(user, "/api/user/" + user + "/bank-balance", Map.of()).status()).isEqualTo(400);
    }
}
