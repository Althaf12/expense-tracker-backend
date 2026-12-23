package com.expensetracker.service;

import java.time.YearMonth;
import java.util.Set;

/** Expenses of these months were added or edited (add, update, import, recurring post). */
public record ExpensesChangedEvent(String userId, Set<YearMonth> months) {}
