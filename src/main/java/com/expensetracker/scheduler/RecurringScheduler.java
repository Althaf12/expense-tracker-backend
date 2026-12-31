package com.expensetracker.scheduler;

import com.expensetracker.service.RecurringService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Posts recurring expenses at the end of the day they are due, so there is a day to mark them as paid by hand.
 * It is before midnight because the month is closed at 00:00 on the 1st, and the last day's expenses belong in it.
 * The run after midnight and the one at startup catch up on earlier days only.
 */
@Component
@ConditionalOnProperty(name = "app.recurring.enabled", havingValue = "true", matchIfMissing = true)
public class RecurringScheduler {

    private final RecurringService service;
    private final Clock clock;

    public RecurringScheduler(RecurringService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    static final LocalTime END_OF_DAY = LocalTime.of(23, 50);

    @Scheduled(cron = "0 50 23 * * ?")
    public void endOfDay() {
        service.postDue(LocalDate.now(clock));
    }

    @Scheduled(cron = "0 10 0 * * ?")
    public void afterMidnight() {
        catchUp();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void atStartup() {
        catchUp();
    }

    /** Today counts only once its end-of-day run is over. */
    private void catchUp() {
        LocalDateTime now = LocalDateTime.now(clock);
        boolean dayIsOver = !now.toLocalTime().isBefore(END_OF_DAY);
        service.postDue(dayIsOver ? now.toLocalDate() : now.toLocalDate().minusDays(1));
    }
}
