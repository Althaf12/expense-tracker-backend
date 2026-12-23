package com.expensetracker.dto;

import java.math.BigDecimal;
import java.util.List;

public final class BudgetDto {

    private BudgetDto() {}

    /** NONE: no budget. OK: under 80%. NEAR: 80% or more. OVER: 100% or more. */
    public enum State { NONE, OK, NEAR, OVER }

    public record BudgetRequest(BigDecimal amount) {}

    /** One active category in a month. {@code suggested} is the sum of its active planned expenses, or null. */
    public record BudgetItem(Integer categoryId, String categoryName, BigDecimal limit, BigDecimal spent,
                             BigDecimal suggested, State state) {}

    /** Totals cover the categories that have a budget. */
    public record BudgetMonth(int year, int month, List<BudgetItem> items, BigDecimal totalLimit, BigDecimal totalSpent) {}
}
