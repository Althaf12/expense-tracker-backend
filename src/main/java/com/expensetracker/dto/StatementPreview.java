package com.expensetracker.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * What a statement would add, for the user to check first.
 *
 * @param startedFrom why it starts where it does: LAST_UPLOAD, BANK_BALANCE, MONTH_CLOSING or BEGINNING
 * @param earlier     lines before that, which are left alone
 */
public record StatementPreview(String startedFrom, LocalDate startDate, int earlier, LocalDate statementDate,
                               BigDecimal statementClosingBalance, List<Line> lines, List<String> messages) {

    /**
     * @param status NEW, EXISTING (in the app already) or CHECK (probably in the app, or expected)
     * @param choice what happens unless the user picks something else: ADD, SKIP, or the key of an option
     */
    public record Line(String ref, LocalDate date, String narration, BigDecimal amount, boolean income,
                       String status, String choice, List<Option> options) {}

    /** An entry the line can be the same as. kind: EXPENSE, INCOME, REFUND, ESTIMATE or RECURRING. */
    public record Option(String key, String kind, String name, BigDecimal amount, LocalDate date) {}
}
