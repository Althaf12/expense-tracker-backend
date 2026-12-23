package com.expensetracker.service;

import com.expensetracker.model.RecurringExpense;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/** When a recurring expense falls. Day 29 to 31 in a shorter month means that month's last day. */
public final class RecurrenceDates {

    private RecurrenceDates() {}

    /** Every occurrence in [from, to], also bounded by the rule's start and end dates. */
    public static List<LocalDate> due(RecurringExpense r, LocalDate from, LocalDate to) {
        List<LocalDate> out = new ArrayList<>();
        LocalDate start = r.getStartDate() != null && r.getStartDate().isAfter(from) ? r.getStartDate() : from;
        LocalDate end = r.getEndDate() != null && r.getEndDate().isBefore(to) ? r.getEndDate() : to;
        if (start.isAfter(end)) return out;
        switch (r.getFrequency()) {
            case WEEKLY -> {
                LocalDate d = start.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(r.getDayOfWeek())));
                for (; !d.isAfter(end); d = d.plusWeeks(1)) out.add(d);
            }
            case MONTHLY -> {
                for (YearMonth m = YearMonth.from(start); !m.isAfter(YearMonth.from(end)); m = m.plusMonths(1)) {
                    addIfWithin(out, m.atDay(Math.min(r.getDayOfMonth(), m.lengthOfMonth())), start, end);
                }
            }
            case YEARLY -> {
                for (int y = start.getYear(); y <= end.getYear(); y++) {
                    YearMonth m = YearMonth.of(y, r.getMonthOfYear());
                    addIfWithin(out, m.atDay(Math.min(r.getDayOfMonth(), m.lengthOfMonth())), start, end);
                }
            }
        }
        return out;
    }

    /** The first occurrence after the given day, or null when the rule has ended by then. */
    public static LocalDate next(RecurringExpense r, LocalDate after) {
        LocalDate from = after.plusDays(1);
        if (r.getStartDate() != null && r.getStartDate().isAfter(from)) from = r.getStartDate();
        List<LocalDate> dates = due(r, from, from.plusYears(1));
        return dates.isEmpty() ? null : dates.get(0);
    }

    private static void addIfWithin(List<LocalDate> out, LocalDate d, LocalDate start, LocalDate end) {
        if (!d.isBefore(start) && !d.isAfter(end)) out.add(d);
    }
}
