package com.expensetracker.controller;

import com.expensetracker.dto.RuleDto.Match;
import com.expensetracker.dto.RuleDto.RuleRequest;
import com.expensetracker.dto.RuleDto.RuleView;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.CategoryRuleService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Category rules for the signed-in user. */
@RestController
@RequestMapping("/api/category-rules")
public class CategoryRuleController {

    private final CategoryRuleService service;

    public CategoryRuleController(CategoryRuleService service) {
        this.service = service;
    }

    @GetMapping
    public List<RuleView> list() {
        return service.list(UserScope.requireCurrentUserId());
    }

    @PostMapping
    public ResponseEntity<RuleView> create(@RequestBody RuleRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.create(UserScope.requireCurrentUserId(), req.keyword(), req.categoryId()));
    }

    @PutMapping("/{id}")
    public RuleView update(@PathVariable Integer id, @RequestBody RuleRequest req) {
        return service.update(UserScope.requireCurrentUserId(), id, req.keyword(), req.categoryId());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Integer id) {
        service.delete(UserScope.requireCurrentUserId(), id);
        return ResponseEntity.noContent().build();
    }

    /** The category a rule gives this name, or a null categoryId when no rule matches */
    @GetMapping("/match")
    public Match match(@RequestParam String name) {
        return service.match(UserScope.requireCurrentUserId(), name).orElse(new Match(null, null));
    }
}
