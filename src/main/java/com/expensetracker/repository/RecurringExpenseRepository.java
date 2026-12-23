package com.expensetracker.repository;

import com.expensetracker.model.RecurringExpense;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RecurringExpenseRepository extends JpaRepository<RecurringExpense, Integer> {

    List<RecurringExpense> findByUserIdOrderByName(String userId);

    Optional<RecurringExpense> findByRecurringIdAndUserId(Integer recurringId, String userId);

    List<RecurringExpense> findByActiveTrue();

    long countByUserId(String userId);
}
