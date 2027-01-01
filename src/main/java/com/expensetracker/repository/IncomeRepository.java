package com.expensetracker.repository;

import com.expensetracker.model.Income;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface IncomeRepository extends JpaRepository<Income, Integer>, JpaSpecificationExecutor<Income> {
    List<Income> findByUserIdAndReceivedDateBetween(String userId, LocalDate start, LocalDate end);
    Page<Income> findByUserIdAndReceivedDateBetween(String userId, LocalDate start, LocalDate end, Pageable pageable);
    List<Income> findByUserId(String userId);
    Page<Income> findByUserId(String userId, Pageable pageable);
    @org.springframework.data.jpa.repository.Query("SELECT COALESCE(SUM(i.amount), 0) FROM Income i WHERE i.userId = :userId AND i.receivedDate <= :until")
    java.math.BigDecimal totalUntil(@org.springframework.data.repository.query.Param("userId") String userId,
                                    @org.springframework.data.repository.query.Param("until") LocalDate until);
    void deleteByUserId(String userId);
}
