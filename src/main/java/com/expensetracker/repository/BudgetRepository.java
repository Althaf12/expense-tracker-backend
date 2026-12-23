package com.expensetracker.repository;

import com.expensetracker.model.Budget;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BudgetRepository extends JpaRepository<Budget, Integer> {

    List<Budget> findByUserId(String userId);

    Optional<Budget> findByUserIdAndCategoryId(String userId, Integer categoryId);
}
