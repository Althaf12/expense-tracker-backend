package com.expensetracker.repository;

import com.expensetracker.model.SavingsGoal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SavingsGoalRepository extends JpaRepository<SavingsGoal, Integer> {

    List<SavingsGoal> findByUserIdOrderByCreatedAtAscGoalIdAsc(String userId);

    Optional<SavingsGoal> findByGoalIdAndUserId(Integer goalId, String userId);

    long countByUserId(String userId);
}
