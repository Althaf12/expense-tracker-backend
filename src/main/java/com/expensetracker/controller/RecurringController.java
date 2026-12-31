package com.expensetracker.controller;

import com.expensetracker.dto.RecurringDto.RecurringList;
import com.expensetracker.dto.RecurringDto.RecurringRequest;
import com.expensetracker.dto.RecurringDto.RecurringView;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.RecurringService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Recurring expenses of the signed-in user. */
@RestController
@RequestMapping("/api/recurring")
public class RecurringController {

    private final RecurringService service;

    public RecurringController(RecurringService service) {
        this.service = service;
    }

    @GetMapping
    public RecurringList list() {
        return service.list(UserScope.requireCurrentUserId());
    }

    @PostMapping
    public ResponseEntity<RecurringView> create(@RequestBody RecurringRequest request) {
        if (request == null) throw new BadRequestException("A body is required");
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(UserScope.requireCurrentUserId(), request));
    }

    @PutMapping("/{id}")
    public RecurringView update(@PathVariable Integer id, @RequestBody RecurringRequest request) {
        if (request == null) throw new BadRequestException("A body is required");
        return service.update(UserScope.requireCurrentUserId(), id, request);
    }

    /** Adds today's occurrence to the expenses now instead of at the end of the day. */
    @PostMapping("/{id}/pay")
    public RecurringView pay(@PathVariable Integer id) {
        return service.pay(UserScope.requireCurrentUserId(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        service.delete(UserScope.requireCurrentUserId(), id);
        return ResponseEntity.noContent().build();
    }
}
