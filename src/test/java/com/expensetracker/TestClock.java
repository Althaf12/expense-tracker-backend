package com.expensetracker;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** The real time unless a test fixes a day; tests put it back afterwards. */
public class TestClock extends Clock {

    private final ZoneId zone = ZoneId.systemDefault();
    private volatile Instant fixed;

    public void set(LocalDate day) {
        fixed = day.atStartOfDay(zone).plusHours(12).toInstant();
    }

    public void reset() {
        fixed = null;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return this;
    }

    @Override
    public Instant instant() {
        Instant f = fixed;
        return f != null ? f : Instant.now();
    }
}
