package com.expensetracker.controller;

import com.expensetracker.dto.BudgetDto.BudgetItem;
import com.expensetracker.dto.BudgetDto.BudgetMonth;
import com.expensetracker.dto.BudgetDto.BudgetRequest;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.BudgetService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.YearMonth;

/** Budgets of the signed-in user. */
@RestController
@RequestMapping("/api/budgets")
public class BudgetController {

    private final BudgetService service;
    private final Clock clock;

    public BudgetController(BudgetService service, Clock clock) {
        this.service = service;
        this.clock = clock;
    }

    /** The month defaults to the current one. */
    @GetMapping
    public BudgetMonth month(@RequestParam(required = false) Integer year, @RequestParam(required = false) Integer month) {
        YearMonth ym;
        try {
            YearMonth now = YearMonth.now(clock);
            ym = YearMonth.of(year == null ? now.getYear() : year, month == null ? now.getMonthValue() : month);
        } catch (DateTimeException e) {
            throw new BadRequestException("year and month must form a valid month");
        }
        return service.month(UserScope.requireCurrentUserId(), ym);
    }

    @PutMapping("/{categoryId}")
    public BudgetItem set(@PathVariable Integer categoryId, @RequestBody BudgetRequest request) {
        return service.set(UserScope.requireCurrentUserId(), categoryId, request == null ? null : request.amount());
    }

    @DeleteMapping("/{categoryId}")
    public ResponseEntity<Void> remove(@PathVariable Integer categoryId) {
        service.remove(UserScope.requireCurrentUserId(), categoryId);
        return ResponseEntity.noContent().build();
    }
}
