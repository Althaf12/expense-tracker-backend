package com.expensetracker.repository;

import com.expensetracker.model.BudgetAlert;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface BudgetAlertRepository extends JpaRepository<BudgetAlert, BudgetAlert.Key> {

    /** 1 when this call recorded the alert, 0 when it was already there: only the first caller emails. */
    @Transactional
    @Modifying
    @Query(nativeQuery = true, value = "INSERT IGNORE INTO budget_alerts (budget_id, alert_year, alert_month, threshold, created_at) "
            + "VALUES (:budgetId, :year, :month, :threshold, NOW())")
    int record(@Param("budgetId") Integer budgetId, @Param("year") int year, @Param("month") int month,
               @Param("threshold") int threshold);
}
