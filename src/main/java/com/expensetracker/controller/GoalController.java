package com.expensetracker.controller;

import com.expensetracker.dto.GoalDto.ContributionRequest;
import com.expensetracker.dto.GoalDto.GoalRequest;
import com.expensetracker.dto.GoalDto.GoalView;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.GoalService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Savings goals of the signed-in user. */
@RestController
@RequestMapping("/api/goals")
public class GoalController {

    private final GoalService service;

    public GoalController(GoalService service) {
        this.service = service;
    }

    @GetMapping
    public List<GoalView> list() {
        return service.list(UserScope.requireCurrentUserId());
    }

    @PostMapping
    public ResponseEntity<GoalView> create(@RequestBody GoalRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(UserScope.requireCurrentUserId(), request));
    }

    @PutMapping("/{id}")
    public GoalView update(@PathVariable Integer id, @RequestBody GoalRequest request) {
        return service.update(UserScope.requireCurrentUserId(), id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        service.delete(UserScope.requireCurrentUserId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/contributions")
    public ResponseEntity<GoalView> contribute(@PathVariable Integer id, @RequestBody ContributionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addContribution(UserScope.requireCurrentUserId(), id, request));
    }

    @DeleteMapping("/{id}/contributions/{contributionId}")
    public GoalView deleteContribution(@PathVariable Integer id, @PathVariable Integer contributionId) {
        return service.deleteContribution(UserScope.requireCurrentUserId(), id, contributionId);
    }
}
