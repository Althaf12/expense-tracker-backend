package com.expensetracker.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;

/**
 * Refreshes the denormalized {@code current_closing_balance} on the {@code users} table after every
 * expense / income / adjustment / monthly-balance change.
 *
 * <p>The formula, which depends on the user's income month preference, is in
 * {@link CurrentBalanceUpdateService}; the monthly job uses the same one.</p>
 */
@Service
public class ClosingBalanceService {

    private final CurrentBalanceUpdateService currentBalanceUpdateService;

    @Autowired
    public ClosingBalanceService(CurrentBalanceUpdateService currentBalanceUpdateService) {
        this.currentBalanceUpdateService = currentBalanceUpdateService;
    }

    /**
     * Recomputes and persists {@code current_closing_balance} for the given user.
     * Also evicts the "users" cache so stale data is never served.
     */
    @CacheEvict(cacheNames = "users", allEntries = true)
    public void recalculate(String userId) {
        currentBalanceUpdateService.updateCurrentBalanceForUser(userId);
    }
}
