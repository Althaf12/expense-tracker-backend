package com.expensetracker.service;

import com.expensetracker.exception.ResourceNotFoundException;
import com.expensetracker.model.Expense;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.repository.ExpenseRepository;
import com.expensetracker.repository.UserExpenseCategoryRepository;
import org.springframework.stereotype.Component;

/** Looks up a category or expense only if it belongs to the user; anything else is "not found". */
@Component
public class Owned {

    private final UserExpenseCategoryRepository categories;
    private final ExpenseRepository expenses;

    public Owned(UserExpenseCategoryRepository categories, ExpenseRepository expenses) {
        this.categories = categories;
        this.expenses = expenses;
    }

    public UserExpenseCategory category(String userId, Integer categoryId) {
        if (categoryId == null) throw new com.expensetracker.exception.BadRequestException("categoryId is required");
        return categories.findByUserExpenseCategoryIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
    }

    public Expense expense(String userId, Integer expenseId) {
        return expenses.findById(expenseId)
                .filter(e -> userId.equals(e.getUserId()))
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
    }
}
