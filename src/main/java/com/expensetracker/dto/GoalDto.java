package com.expensetracker.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class GoalDto {

    private GoalDto() {}

    public record GoalRequest(String name, BigDecimal targetAmount, LocalDate targetDate) {}

    /** {@code amount} is negative for money taken back out. {@code date} defaults to today. */
    public record ContributionRequest(BigDecimal amount, LocalDate date, String note) {}

    public record ContributionView(Integer id, BigDecimal amount, LocalDate date, String note) {}

    /**
     * {@code perMonthNeeded}: what is left divided by the months left, counting the current one; null without a
     * target date or once reached.
     */
    public record GoalView(Integer id, String name, BigDecimal targetAmount, LocalDate targetDate, BigDecimal saved,
                           boolean reached, BigDecimal perMonthNeeded, List<ContributionView> contributions) {}
}
