package com.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * What the analytics page needs to draw every chart: one short row per expense and income, newest first.
 * The page adds them up itself, so choosing a category or another comparison needs no further request.
 *
 * @param incomeMonthPreference P: income counts for the month after it was received; C: for the same month
 * @param truncated             the oldest expenses were left out because there are too many
 */
public record AnalyticsRecords(String incomeMonthPreference, boolean truncated, List<Spent> expenses, List<Received> incomes) {

    /** An expense net of its completed adjustments. The merchant is left out when the name has none. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Spent(Integer id, LocalDate date, String name, String merchant, String category, BigDecimal amount) {}

    public record Received(LocalDate date, String source, BigDecimal amount) {}
}
