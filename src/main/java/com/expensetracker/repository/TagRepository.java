package com.expensetracker.repository;

import com.expensetracker.model.Tag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TagRepository extends JpaRepository<Tag, Integer> {

    Optional<Tag> findByUserIdAndNameIgnoreCase(String userId, String name);

    /** Each row: tag name, expense id, amount, date: one per tagged expense of the user. */
    @Query("select t.name, e.expensesId, e.expenseAmount, e.expenseDate from Tag t, ExpenseTag et, Expense e "
            + "where t.userId = :userId and et.tagId = t.tagId and e.expensesId = et.expensesId")
    List<Object[]> taggedExpenses(@Param("userId") String userId);
}
