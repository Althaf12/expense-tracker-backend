package com.expensetracker.repository;

import com.expensetracker.model.RecurringPosting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface RecurringPostingRepository extends JpaRepository<RecurringPosting, RecurringPosting.Key> {

    /** 1 when this call claimed the occurrence, 0 when it was posted before (even if that expense is gone). */
    @Modifying
    @Query(nativeQuery = true, value = "INSERT IGNORE INTO recurring_postings (recurring_id, occurrence_date, created_at) "
            + "VALUES (:recurringId, :date, NOW())")
    int claim(@Param("recurringId") Integer recurringId, @Param("date") LocalDate date);

    @Modifying
    @Query("update RecurringPosting p set p.expensesId = :expenseId where p.recurringId = :recurringId and p.occurrenceDate = :date")
    int attach(@Param("recurringId") Integer recurringId, @Param("date") LocalDate date, @Param("expenseId") Integer expenseId);

    @Query("select p.occurrenceDate from RecurringPosting p where p.recurringId = :recurringId and p.occurrenceDate between :from and :to")
    List<LocalDate> postedBetween(@Param("recurringId") Integer recurringId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select p.expensesId from RecurringPosting p where p.expensesId in :expenseIds")
    List<Integer> postedAmong(@Param("expenseIds") Collection<Integer> expenseIds);
}
