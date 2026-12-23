package com.expensetracker.dto;

import com.expensetracker.model.RecurringExpense.Frequency;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class RecurringDto {

    private RecurringDto() {}

    /** {@code active} null means true. */
    public record RecurringRequest(String name, BigDecimal amount, Integer categoryId, Frequency frequency,
                                   Integer dayOfMonth, Integer dayOfWeek, Integer monthOfYear,
                                   LocalDate startDate, LocalDate endDate, Boolean active) {}

    /** {@code monthlyAmount}: weekly × 52 / 12, yearly / 12. {@code nextDate} is null once the rule has ended. */
    public record RecurringView(Integer id, String name, BigDecimal amount, Integer categoryId, String categoryName,
                                Frequency frequency, Integer dayOfMonth, Integer dayOfWeek, Integer monthOfYear,
                                LocalDate startDate, LocalDate endDate, boolean active, LocalDate nextDate,
                                BigDecimal monthlyAmount) {}

    /** {@code monthlyTotal} counts active rules only. */
    public record RecurringList(List<RecurringView> items, BigDecimal monthlyTotal) {}
}
