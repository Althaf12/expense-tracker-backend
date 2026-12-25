package com.expensetracker.api;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Which incomes belong to a date range: in the reports, in the range summary and in the Income page's total. */
class IncomeRangeApiTest extends ApiTestBase {

    void income(String user, String source, String amount, String date) throws Exception {
        Reply r = post(user, "/api/income/add", Map.of("userId", user, "source", source, "amount", amount,
                "receivedDate", date, "month", "any", "year", 2026));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    /** One income on the first and last day of March to June, each with its own amount. */
    String userWithIncomes(String preference) throws Exception {
        String user = signedIn();
        Reply r = post(user, "/api/user/preferences", Map.of("userId", user, "incomeMonth", preference));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        income(user, "MarchFirst", "1.00", "2026-03-01");
        income(user, "MarchLast", "2.00", "2026-03-31");
        income(user, "AprilFirst", "4.00", "2026-04-01");
        income(user, "AprilLast", "8.00", "2026-04-30");
        income(user, "MayFirst", "16.00", "2026-05-01");
        income(user, "MayLast", "32.00", "2026-05-31");
        income(user, "JuneFirst", "64.00", "2026-06-01");
        income(user, "JuneLast", "128.00", "2026-06-30");
        return user;
    }

    void assertSummaryIncome(String user, String start, String end, String expected) throws Exception {
        Reply r = post(user, "/api/analytics/summary/range", Map.of("userId", user, "start", start, "end", end));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        assertThat(r.body().get("totalIncome").decimalValue()).isEqualByComparingTo(expected);
    }

    String excel(String user, String type, String start, String end) throws Exception {
        Reply r = get(user, "/api/reports/" + type + "/excel?userId=" + user + "&startDate=" + start + "&endDate=" + end);
        assertThat(r.status()).isEqualTo(200);
        StringBuilder text = new StringBuilder();
        DataFormatter format = new DataFormatter();
        try (Workbook book = new XSSFWorkbook(new ByteArrayInputStream(r.raw().body()))) {
            for (Sheet sheet : book) for (Row row : sheet) for (Cell cell : row) text.append(format.formatCellValue(cell)).append('\n');
        }
        return text.toString();
    }

    @Test
    void previousMonthPreferenceCountsAsManyIncomeMonthsAsTheRangeHas() throws Exception {
        String user = userWithIncomes("P");
        assertSummaryIncome(user, "2026-05-01", "2026-06-30", "60.00"); // April and May
        assertSummaryIncome(user, "2026-05-01", "2026-05-31", "12.00"); // April
        assertSummaryIncome(user, "2026-05-10", "2026-06-05", "60.00"); // a started month has its whole income
    }

    @Test
    void currentMonthPreferenceKeepsTheRangeAsItIs() throws Exception {
        String user = userWithIncomes("C");
        assertSummaryIncome(user, "2026-05-01", "2026-06-30", "240.00");
        assertSummaryIncome(user, "2026-05-10", "2026-06-05", "96.00");
    }

    @Test
    void reportsLeaveOutTheIncomeThatPaysForTheMonthAfterTheRange() throws Exception {
        String user = userWithIncomes("P");
        for (String type : new String[]{"income", "all"}) {
            assertThat(excel(user, type, "2026-05-01", "2026-06-30")).as(type)
                    .contains("AprilFirst", "AprilLast", "MayFirst", "MayLast")
                    .doesNotContain("MarchLast", "JuneFirst", "JuneLast");
        }
    }

    @Test
    void incomeListTotalIsTheSumOfEveryListedRow() throws Exception {
        String user = userWithIncomes("P"); // the list shows incomes by the day they came in, whatever the preference
        for (int i = 0; i < 10; i++) income(user, "Interest", "100.00", "2026-05-15");
        Map<String, Map<String, Object>> lists = Map.of(
                "month", Map.of("month", 5, "year", 2026),
                "year", Map.of("year", 2026),
                "range", Map.of("fromMonth", "05", "fromYear", "2026", "toMonth", "06", "toYear", "2026"));
        Map<String, String> totals = Map.of("month", "1048.00", "year", "1255.00", "range", "1240.00");
        for (String path : lists.keySet()) {
            Map<String, Object> body = new HashMap<>(lists.get(path));
            body.put("userId", user);
            body.put("size", 10);
            Reply all = post(user, "/api/income/" + path, body);
            assertThat(all.body().get("totalPages").asInt()).as(path).isEqualTo(2);
            assertThat(all.body().path("totalAmount").asString()).as(path).isNotBlank();
            assertThat(all.body().get("totalAmount").decimalValue()).as(path).isEqualByComparingTo(totals.get(path));

            body.put("filterSource", "interest");
            assertThat(post(user, "/api/income/" + path, body).body().get("totalAmount").decimalValue()).as(path).isEqualByComparingTo("1000.00");
            body.put("filterSource", "nothing");
            assertThat(post(user, "/api/income/" + path, body).body().get("totalAmount").decimalValue()).as(path).isEqualByComparingTo("0");
        }
    }
}
