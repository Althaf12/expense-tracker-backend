package com.expensetracker.api;

import com.expensetracker.service.IncomeEstimatesService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** What the job on the 1st does with income estimates. */
class IncomeEstimatesCopyApiTest extends ApiTestBase {

    @Autowired
    IncomeEstimatesService estimates;
    @Autowired
    JdbcTemplate jdbc;

    private void estimate(String user, String source, String date, String month, int year) throws Exception {
        Reply r = post(user, "/api/income-estimates/" + user, Map.of("source", source, "amount", 100,
                "receivedDate", date, "month", month, "year", year));
        assertThat(r.status()).as(r.text()).isLessThan(300);
    }

    private List<String> rows(String table, String user) {
        return jdbc.queryForList("SELECT CONCAT(source, ' ', month, ' ', year, ' ', received_date) FROM " + table
                + " WHERE user_id = ? ORDER BY source, received_date", String.class, user);
    }

    @Test
    void copiedIncomeEstimatesMoveOnToTheNextMonth() throws Exception {
        String user = signedIn();
        estimate(user, "Farheen Salary", "2026-12-29", "December", 2026);
        estimate(user, "Later", "2027-02-01", "February", 2027);
        estimate(user, "Rent", "2027-01-31", "January", 2027);

        clock.set(LocalDate.of(2027, 1, 1));
        estimates.syncAllIncomeEstimatesToIncome();
        assertThat(rows("income", user)).containsExactly("Farheen Salary December 2026 2026-12-29", "Rent January 2027 2027-01-31");
        assertThat(rows("income_estimates", user)).containsExactly("Farheen Salary January 2027 2027-01-29",
                "Later February 2027 2027-02-01", "Rent February 2027 2027-02-28");

        clock.set(LocalDate.of(2027, 2, 1));
        estimates.syncAllIncomeEstimatesToIncome();
        clock.set(LocalDate.of(2027, 3, 1));
        estimates.syncAllIncomeEstimatesToIncome();
        // The 29th and the 31st come back after February
        assertThat(rows("income_estimates", user)).containsExactly("Farheen Salary March 2027 2027-03-29",
                "Later April 2027 2027-04-01", "Rent April 2027 2027-04-30");
        assertThat(rows("income", user)).contains("Farheen Salary February 2027 2027-02-28", "Rent March 2027 2027-03-31");
    }

    @Test
    void theOnesLeftInAnEarlierMonthAreMovedOnce() throws Exception {
        String user = signedIn();
        estimate(user, "Old", "2026-08-31", "August", 2026);
        estimate(user, "Salary", "2026-12-25", "December", 2026);
        estimate(user, "Stays", "2027-01-05", "January", 2027);
        String sql = new ClassPathResource("db/migration/V7__income_estimates_move_on.sql").getContentAsString(StandardCharsets.UTF_8);
        jdbc.update(sql.substring(sql.lastIndexOf("UPDATE income_estimates")).replace(";", "") + " AND user_id = ?", user);
        assertThat(rows("income_estimates", user)).containsExactly("Old January 2027 2027-01-31",
                "Salary January 2027 2027-01-25", "Stays January 2027 2027-01-05");
    }
}
