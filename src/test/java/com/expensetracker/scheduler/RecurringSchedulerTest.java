package com.expensetracker.scheduler;

import com.expensetracker.service.RecurringService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class RecurringSchedulerTest {

    static final LocalDate TODAY = LocalDate.of(2027, 1, 31);
    final RecurringService service = mock(RecurringService.class);

    RecurringScheduler at(int hour, int minute) {
        ZoneId zone = ZoneId.of("Asia/Kolkata");
        return new RecurringScheduler(service, Clock.fixed(TODAY.atTime(hour, minute).atZone(zone).toInstant(), zone));
    }

    @Test
    void addsTodaysAtTheEndOfTheDay() {
        at(23, 50).endOfDay();
        verify(service).postDue(TODAY);
    }

    @Test
    void aRestartDuringTheDayLeavesTodaysToBePaidByHand() {
        at(12, 0).atStartup();
        verify(service).postDue(TODAY.minusDays(1));
        verifyNoMoreInteractions(service);
    }

    @Test
    void afterMidnightOnlyEarlierDaysAreCaughtUp() {
        at(0, 10).afterMidnight();
        verify(service).postDue(TODAY.minusDays(1));
        verifyNoMoreInteractions(service);
    }

    @Test
    void aRestartAfterTheEndOfDayRunCountsToday() {
        at(23, 55).atStartup();
        verify(service).postDue(TODAY);
    }
}
