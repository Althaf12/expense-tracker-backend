package com.expensetracker.scheduler;

import com.expensetracker.service.RecurringService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/** Posts recurring expenses every day at 00:10, and once at startup to catch up after downtime. */
@Component
@ConditionalOnProperty(name = "app.recurring.enabled", havingValue = "true", matchIfMissing = true)
public class RecurringScheduler {

    private final RecurringService service;
    private final Clock clock;

    public RecurringScheduler(RecurringService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(cron = "0 10 0 * * ?")
    public void daily() {
        service.postDue(LocalDate.now(clock));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void atStartup() {
        service.postDue(LocalDate.now(clock));
    }
}
