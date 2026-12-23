package com.expensetracker.repository;

import com.expensetracker.model.GoalContribution;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GoalContributionRepository extends JpaRepository<GoalContribution, Integer> {

    List<GoalContribution> findByGoalIdInOrderByContributionDateDescContributionIdDesc(Collection<Integer> goalIds);

    Optional<GoalContribution> findByContributionIdAndGoalId(Integer contributionId, Integer goalId);

    long countByGoalId(Integer goalId);
}
