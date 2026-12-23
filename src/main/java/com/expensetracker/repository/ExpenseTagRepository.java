package com.expensetracker.repository;

import com.expensetracker.model.ExpenseTag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface ExpenseTagRepository extends JpaRepository<ExpenseTag, ExpenseTag.Key> {

    @Modifying
    @Query("delete from ExpenseTag et where et.expensesId = :expenseId")
    void deleteByExpenseId(@Param("expenseId") Integer expenseId);

    /** Each row: expense id, tag name; ordered by name. */
    @Query("select et.expensesId, t.name from ExpenseTag et, Tag t where t.tagId = et.tagId "
            + "and et.expensesId in :expenseIds order by t.name")
    List<Object[]> namesFor(@Param("expenseIds") Collection<Integer> expenseIds);
}
