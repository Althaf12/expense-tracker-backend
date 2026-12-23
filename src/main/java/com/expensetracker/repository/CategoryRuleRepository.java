package com.expensetracker.repository;

import com.expensetracker.model.CategoryRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CategoryRuleRepository extends JpaRepository<CategoryRule, Integer> {

    List<CategoryRule> findByUserIdOrderByKeyword(String userId);

    Optional<CategoryRule> findByUserIdAndKeyword(String userId, String keyword);

    Optional<CategoryRule> findByRuleIdAndUserId(Integer ruleId, String userId);

    long countByUserId(String userId);
}
