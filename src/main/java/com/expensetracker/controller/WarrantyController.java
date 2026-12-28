package com.expensetracker.controller;

import com.expensetracker.dto.WarrantyDto.WarrantyRequest;
import com.expensetracker.dto.WarrantyDto.WarrantyView;
import com.expensetracker.security.UserScope;
import com.expensetracker.service.WarrantyService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Warranty end dates of the things the signed-in user bought. */
@RestController
@RequestMapping("/api")
public class WarrantyController {

    private final WarrantyService service;

    public WarrantyController(WarrantyService service) {
        this.service = service;
    }

    @GetMapping("/warranties")
    public List<WarrantyView> all() {
        return service.list(UserScope.requireCurrentUserId());
    }

    @GetMapping("/expenses/{expenseId}/warranties")
    public List<WarrantyView> list(@PathVariable Integer expenseId) {
        return service.listOf(UserScope.requireCurrentUserId(), expenseId);
    }

    @PostMapping("/expenses/{expenseId}/warranties")
    public ResponseEntity<WarrantyView> add(@PathVariable Integer expenseId, @RequestBody WarrantyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.add(UserScope.requireCurrentUserId(), expenseId, request));
    }

    @PutMapping("/warranties/{warrantyId}")
    public WarrantyView update(@PathVariable Integer warrantyId, @RequestBody WarrantyRequest request) {
        return service.update(UserScope.requireCurrentUserId(), warrantyId, request);
    }

    @DeleteMapping("/warranties/{warrantyId}")
    public ResponseEntity<Void> delete(@PathVariable Integer warrantyId) {
        service.delete(UserScope.requireCurrentUserId(), warrantyId);
        return ResponseEntity.noContent().build();
    }
}
