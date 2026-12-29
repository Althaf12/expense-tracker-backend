package com.expensetracker.dto;

import com.expensetracker.model.RecurringExpense.Frequency;
import com.expensetracker.model.RecurringExpense.Type;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class RecurringDto {

    private RecurringDto() {}

    /**
     * {@code active} null means true. {@code type} null keeps the current one (OTHER for a new rule).
     * {@code paymentsLeft}, for example the EMIs left on a loan, counts the next payment too and decides the
     * end date in place of {@code endDate}.
     */
    public record RecurringRequest(String name, BigDecimal amount, Integer categoryId, Frequency frequency,
                                   Integer dayOfMonth, Integer dayOfWeek, Integer monthOfYear,
                                   LocalDate startDate, LocalDate endDate, Boolean active,
                                   Type type, Integer paymentsLeft) {}

    /**
     * {@code monthlyAmount}: weekly × 52 / 12, yearly / 12. {@code nextDate} is null once the rule has ended.
     * {@code paymentsLeft} is null without an end date, and stands still while paused. {@code nextMonthDates}
     * are the days it falls on in the coming calendar month.
     */
    public record RecurringView(Integer id, String name, BigDecimal amount, Integer categoryId, String categoryName,
                                Frequency frequency, Integer dayOfMonth, Integer dayOfWeek, Integer monthOfYear,
                                LocalDate startDate, LocalDate endDate, boolean active, LocalDate nextDate,
                                BigDecimal monthlyAmount, Type type, Integer paymentsLeft,
                                List<LocalDate> nextMonthDates) {}

    /** {@code monthlyTotal} counts active rules that have not ended. */
    public record RecurringList(List<RecurringView> items, BigDecimal monthlyTotal) {}
}
