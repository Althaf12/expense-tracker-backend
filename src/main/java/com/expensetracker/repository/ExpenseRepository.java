package com.expensetracker.repository;

import com.expensetracker.model.Expense;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface ExpenseRepository extends JpaRepository<Expense, Integer>, JpaSpecificationExecutor<Expense> {
    List<Expense> findByUserIdOrderByExpenseDateDescExpensesIdDesc(String userId);
    Page<Expense> findByUserId(String userId, Pageable pageable);
    List<Expense> findByUserIdAndExpenseDateBetween(String userId, LocalDate start, LocalDate end);
    List<Expense> findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescExpensesIdDesc(String userId, LocalDate start, LocalDate end);
    Page<Expense> findByUserIdAndExpenseDateBetween(String userId, LocalDate start, LocalDate end, Pageable pageable);
    /** Id, date, name, category id and amount of each expense, newest first, without loading entities. */
    @Query("SELECT e.expensesId, e.expenseDate, e.expenseName, e.userExpenseCategoryId, e.expenseAmount FROM Expense e "
            + "WHERE e.userId = :userId AND e.expenseDate BETWEEN :start AND :end ORDER BY e.expenseDate DESC, e.expensesId DESC")
    List<Object[]> findAnalyticsRows(@Param("userId") String userId, @Param("start") LocalDate start,
                                     @Param("end") LocalDate end, Pageable limit);
    @Query("SELECT COALESCE(SUM(e.expenseAmount), 0) FROM Expense e WHERE e.userId = :userId AND e.expenseDate <= :until")
    java.math.BigDecimal totalUntil(@Param("userId") String userId, @Param("until") LocalDate until);
    void deleteByUserId(String userId);
    boolean existsByUserExpenseCategoryId(Integer userExpenseCategoryId);
    @Query("SELECT DISTINCT e.userExpenseCategoryId FROM Expense e WHERE e.userId = :userId AND e.userExpenseCategoryId IS NOT NULL")
    List<Integer> findDistinctUserExpenseCategoryIdByUserId(@Param("userId") String userId);
}
