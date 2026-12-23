package com.expensetracker.service;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

class BudgetEmailServiceTest {

    @Test
    void subjectNamesCategoryThresholdAndMonth() {
        assertThat(BudgetEmailService.subject("Food", 80, YearMonth.of(2026, 12))).isEqualTo("Food budget: 80% used in December");
    }

    @Test
    void bodyEscapesTheCategoryNameAndShowsRupees() {
        String body = BudgetEmailService.body("<b>Food</b>", 100, YearMonth.of(2026, 12),
                new BigDecimal("4200"), new BigDecimal("4000"), "INR");
        assertThat(body).doesNotContain("<b>Food</b>").contains("&lt;b&gt;Food&lt;/b&gt;");
        assertThat(body).contains("₹4,200.00").contains("whole");
    }
}
