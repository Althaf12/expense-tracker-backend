package com.expensetracker.api;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The current balance counts the income month the user chose, after every change. */
class CurrentBalanceApiTest extends ApiTestBase {

    // The balance always follows the real month, so these dates do too
    private final LocalDate thisMonth = LocalDate.now().withDayOfMonth(1);
    private final LocalDate lastMonth = thisMonth.minusMonths(1);

    @Test
    void currentMonthIncomeIsCountedWhenChosen() throws Exception {
        String user = signedInCounting("C");
        income(user, "1000", lastMonth);
        income(user, "500", thisMonth);
        // An income of a closed month is still money in the bank
        assertThat(balance(user)).isEqualByComparingTo("1500");

        expense(user, "Lunch", "100", category(user, "Food"), thisMonth);
        assertThat(balance(user)).isEqualByComparingTo("1400");
    }

    @Test
    void previousMonthIncomeIsCountedWhenChosen() throws Exception {
        String user = signedInCounting("P");
        income(user, "1000", lastMonth);
        income(user, "500", thisMonth);
        assertThat(balance(user)).isEqualByComparingTo("1000");

        expense(user, "Lunch", "100", category(user, "Food"), thisMonth);
        assertThat(balance(user)).isEqualByComparingTo("900");
    }

    private String signedInCounting(String incomeMonth) throws Exception {
        String user = signedIn();
        Reply r = post(user, "/api/user/preferences", Map.of("userId", user, "incomeMonth", incomeMonth));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return user;
    }

    private void income(String user, String amount, LocalDate received) throws Exception {
        Reply r = post(user, "/api/income/add", Map.of("userId", user, "source", "Salary", "amount", amount,
                "receivedDate", received.toString(), "month", received.getMonth().toString(), "year", received.getYear()));
        assertThat(r.status()).as(r.text()).isEqualTo(200);
    }

    private BigDecimal balance(String user) throws Exception {
        Reply r = get(user, "/api/user/" + user + "/current-balance");
        assertThat(r.status()).as(r.text()).isEqualTo(200);
        return r.body().get("currentClosingBalance").decimalValue();
    }
}
