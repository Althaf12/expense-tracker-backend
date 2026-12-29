package com.expensetracker.service;

import com.expensetracker.model.RecurringExpense;
import com.expensetracker.model.RecurringExpense.Frequency;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RecurrenceDatesTest {

    static RecurringExpense rule(Frequency f, Integer dayOfMonth, Integer dayOfWeek, Integer monthOfYear, LocalDate start, LocalDate end) {
        RecurringExpense r = new RecurringExpense();
        r.setFrequency(f);
        r.setDayOfMonth(dayOfMonth);
        r.setDayOfWeek(dayOfWeek);
        r.setMonthOfYear(monthOfYear);
        r.setStartDate(start);
        r.setEndDate(end);
        return r;
    }

    @Test
    void shortMonthsPostOnTheLastDay() {
        RecurringExpense day31 = rule(Frequency.MONTHLY, 31, null, null, LocalDate.of(2027, 1, 1), null);
        assertThat(RecurrenceDates.due(day31, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 4, 30)))
                .containsExactly(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31), LocalDate.of(2027, 4, 30));
        assertThat(RecurrenceDates.due(day31, LocalDate.of(2028, 2, 1), LocalDate.of(2028, 2, 29)))
                .containsExactly(LocalDate.of(2028, 2, 29));

        RecurringExpense leap = rule(Frequency.YEARLY, 29, null, 2, LocalDate.of(2028, 1, 1), null);
        assertThat(RecurrenceDates.due(leap, LocalDate.of(2028, 1, 1), LocalDate.of(2030, 12, 31)))
                .containsExactly(LocalDate.of(2028, 2, 29), LocalDate.of(2029, 2, 28), LocalDate.of(2030, 2, 28));
    }

    @Test
    void weeklyOnMonday() {
        RecurringExpense monday = rule(Frequency.WEEKLY, null, 1, null, LocalDate.of(2026, 12, 1), null);
        assertThat(RecurrenceDates.due(monday, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 21)))
                .containsExactly(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 21));
    }

    @Test
    void startAndEndBoundTheDates() {
        RecurringExpense r = rule(Frequency.MONTHLY, 5, null, null, LocalDate.of(2026, 3, 6), LocalDate.of(2026, 6, 4));
        assertThat(RecurrenceDates.due(r, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)))
                .containsExactly(LocalDate.of(2026, 4, 5), LocalDate.of(2026, 5, 5));
    }

    @Test
    void nextIsTheFirstDateAfter() {
        RecurringExpense r = rule(Frequency.MONTHLY, 31, null, null, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 1));
        assertThat(RecurrenceDates.next(r, LocalDate.of(2027, 1, 31))).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(RecurrenceDates.next(r, LocalDate.of(2027, 2, 28))).isNull();
        assertThat(RecurrenceDates.next(r, LocalDate.of(2026, 6, 1))).isEqualTo(LocalDate.of(2027, 1, 31));
    }

    @Test
    void nthCountsFromTheFirstDateOn() {
        RecurringExpense day31 = rule(Frequency.MONTHLY, 31, null, null, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2));
        assertThat(RecurrenceDates.nth(day31, LocalDate.of(2026, 12, 26), 1)).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(RecurrenceDates.nth(day31, LocalDate.of(2026, 12, 26), 39)).isEqualTo(LocalDate.of(2030, 2, 28));
        RecurringExpense fifth = rule(Frequency.MONTHLY, 5, null, null, LocalDate.of(2026, 1, 1), null);
        assertThat(RecurrenceDates.nth(fifth, LocalDate.of(2026, 12, 6), 1)).isEqualTo(LocalDate.of(2027, 1, 5));
        RecurringExpense later = rule(Frequency.WEEKLY, null, 1, null, LocalDate.of(2027, 1, 5), null);
        assertThat(RecurrenceDates.nth(later, LocalDate.of(2026, 12, 26), 2)).isEqualTo(LocalDate.of(2027, 1, 18));
        RecurringExpense yearly = rule(Frequency.YEARLY, 29, null, 2, LocalDate.of(2026, 1, 1), null);
        assertThat(RecurrenceDates.nth(yearly, LocalDate.of(2026, 3, 1), 2)).isEqualTo(LocalDate.of(2028, 2, 29));
    }
}
