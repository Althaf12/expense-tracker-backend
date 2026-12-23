package com.expensetracker.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Expense names from a statement: the first 25 characters, then any '*' removed. */
class ImportedExpenseNameTest {

    @Test
    void keepsTheFirst25CharactersThenDropsStars() {
        assertThat(BankStatementImportService.expenseNameFor("UPI-M SAI TEJA-************ARI9@OKICICI-"))
                .isEqualTo("UPI-M SAI TEJA-");
        assertThat(BankStatementImportService.expenseNameFor("POS 416021XXXXXX0203 634711396941 13DEC2"))
                .isEqualTo("POS 416021XXXXXX0203 6347");
        assertThat(BankStatementImportService.expenseNameFor("UPI-THE JAWED HABIB SALO-***************"))
                .isEqualTo("UPI-THE JAWED HABIB SALO-");
    }

    @Test
    void shortNamesStayAsTheyAre() {
        assertThat(BankStatementImportService.expenseNameFor("UPI-ALLAM")).isEqualTo("UPI-ALLAM");
    }

    @Test
    void emptyOrOnlyStarsFallsBack() {
        assertThat(BankStatementImportService.expenseNameFor(null)).isEqualTo("Bank Statement Import");
        assertThat(BankStatementImportService.expenseNameFor("   ")).isEqualTo("Bank Statement Import");
        assertThat(BankStatementImportService.expenseNameFor("*****")).isEqualTo("Bank Statement Import");
    }
}
