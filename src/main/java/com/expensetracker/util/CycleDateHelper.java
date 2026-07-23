package com.expensetracker.util;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Utility for per-user monthly cycle date calculations.
 *
 * <p>A user's {@code monthlyCycleDate} is the last day of their accounting month:</p>
 * <ul>
 *   <li>{@code null} or {@code >= 31} → defaults to the last calendar day of each month.</li>
 *   <li>{@code 1–30} → the effective end date is {@code min(cycleDate, lastDayOfMonth)}
 *       so short months (e.g. February) are handled gracefully.</li>
 * </ul>
 *
 * <p>The scheduler fires at midnight (00:00) every day.  It should process a user when
 * <em>yesterday</em> was their effective cycle-end date, because the cycle has just closed
 * and a new cycle begins today.</p>
 */
public final class CycleDateHelper {

    private CycleDateHelper() {}

    /**
     * Returns {@code true} when the scheduler (running at the start of {@code today})
     * should trigger the monthly cycle for the given user.
     *
     * <p>Logic: yesterday = today − 1.  If yesterday's day-of-month matches the user's
     * effective cycle-end date for that month, we fire.</p>
     *
     * @param today     the date the scheduler is running (i.e. {@link LocalDate#now()})
     * @param cycleDate the user's stored {@code monthly_cycle_date}, may be {@code null}
     * @return {@code true} if the monthly process should run for this user today
     */
    public static boolean shouldFireToday(LocalDate today, Integer cycleDate) {
        LocalDate yesterday = today.minusDays(1);
        return isEffectiveCycleEnd(yesterday, cycleDate);
    }

    /**
     * Returns {@code true} if {@code date} is the effective cycle-end date for the user.
     *
     * @param date      the date to test
     * @param cycleDate the user's stored {@code monthly_cycle_date}, may be {@code null}
     */
    public static boolean isEffectiveCycleEnd(LocalDate date, Integer cycleDate) {
        int lastDayOfMonth = date.lengthOfMonth();

        if (cycleDate == null || cycleDate >= 31) {
            // Default behaviour: cycle ends on the last calendar day of the month.
            return date.getDayOfMonth() == lastDayOfMonth;
        }

        // For cycle dates 1–30: cap to the actual last day of the month.
        // e.g. cycleDate=30 in February → effectiveEnd = 28 (or 29 in leap year).
        //      cycleDate=29 in a 28-day Feb → effectiveEnd = 28.
        int effectiveEnd = Math.min(cycleDate, lastDayOfMonth);
        return date.getDayOfMonth() == effectiveEnd;
    }

    /**
     * Returns {@code true} when a reminder email should be sent to the user today —
     * i.e., when <em>tomorrow</em> is their effective cycle-end date.
     *
     * <p>Examples:</p>
     * <ul>
     *   <li>null / 31 (default): cycle ends on last calendar day → reminder fires on the
     *       second-to-last day of the month.</li>
     *   <li>25: cycle ends on the 25th → reminder fires on the 24th.</li>
     *   <li>30 in February (28 days): effective end = 28th → reminder fires on the 27th.</li>
     * </ul>
     *
     * @param today     the current date
     * @param cycleDate the user's stored {@code monthly_cycle_date}, may be {@code null}
     * @return {@code true} if a reminder email should be sent to this user today
     */
    public static boolean shouldSendReminderToday(LocalDate today, Integer cycleDate) {
        LocalDate tomorrow = today.plusDays(1);
        return isEffectiveCycleEnd(tomorrow, cycleDate);
    }

    /**
     * Returns the {@link YearMonth} that should be processed when the cycle fires.
     *
     * <p>This is the calendar month of the cycle-end day (yesterday), so that:</p>
     * <ul>
     *   <li>Default (last-of-month): scheduler fires on 1st, yesterday = last of prev month
     *       → returns previous month.  Correct.</li>
     *   <li>cycleDate = 25: scheduler fires on 26th, yesterday = 25th of current month
     *       → returns current calendar month (data up to the 25th).</li>
     * </ul>
     *
     * @param today the date the scheduler is running
     */
    public static YearMonth resolveTargetMonth(LocalDate today) {
        return YearMonth.from(today.minusDays(1));
    }
}

