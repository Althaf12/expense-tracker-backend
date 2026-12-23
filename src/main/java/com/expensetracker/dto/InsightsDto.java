package com.expensetracker.dto;

import com.expensetracker.dto.BudgetDto.BudgetItem;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class InsightsDto {

    private InsightsDto() {}

    /** Net spend of a category this month against last month; {@code changePercent} rounded to whole percent. */
    public record CategoryChange(Integer categoryId, String categoryName, BigDecimal thisMonth, BigDecimal lastMonth,
                                 int changePercent) {}

    /** Expenses grouped by merchant keyword (as category rules use), or by the whole name when there is none. */
    public record Merchant(String name, BigDecimal total, int count) {}

    public record ExpenseRef(Integer id, String name, BigDecimal amount, LocalDate date, String categoryName) {}

    public record CategoryTotal(Integer categoryId, String categoryName, BigDecimal total) {}

    public record TagTotal(String name, BigDecimal total, int count) {}

    public record MonthInsights(int year, int month, BigDecimal totalThisMonth, BigDecimal totalLastMonth,
                                List<CategoryChange> categoryChanges, List<Merchant> topMerchants,
                                ExpenseRef biggestExpense, BigDecimal subscriptionsMonthly, List<BudgetItem> budgetsAtRisk) {}

    /** {@code savedPercent}: share of income not spent, one decimal; null without income. {@code monthly}: 12 totals. */
    public record YearReview(int year, BigDecimal totalSpent, BigDecimal totalIncome, BigDecimal savedPercent,
                             int expenseCount, List<BigDecimal> monthly, List<CategoryTotal> categories,
                             List<Merchant> topMerchants, ExpenseRef biggestExpense, List<TagTotal> topTags) {}
}
