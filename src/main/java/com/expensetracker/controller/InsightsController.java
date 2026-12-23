package com.expensetracker.controller;

import com.expensetracker.dto.InsightsDto.MonthInsights;
import com.expensetracker.dto.InsightsDto.YearReview;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.InsightsService;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.YearMonth;

/** Insights for the signed-in user. */
@RestController
@RequestMapping("/api/insights")
public class InsightsController {

    private final InsightsService service;
    private final Clock clock;

    public InsightsController(InsightsService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    /** The month defaults to the current one. */
    @GetMapping
    public MonthInsights month(@RequestParam(required = false) Integer year, @RequestParam(required = false) Integer month) {
        YearMonth ym;
        try {
            YearMonth now = YearMonth.now(clock);
            ym = YearMonth.of(year == null ? now.getYear() : year, month == null ? now.getMonthValue() : month);
        } catch (DateTimeException e) {
            throw new BadRequestException("year and month must form a valid month");
        }
        return service.month(UserScope.requireCurrentUserId(), ym);
    }

    @GetMapping("/year/{year}")
    public YearReview year(@PathVariable int year) {
        return service.year(UserScope.requireCurrentUserId(), year);
    }
}
