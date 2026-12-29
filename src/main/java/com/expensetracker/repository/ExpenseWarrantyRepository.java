package com.expensetracker.repository;

import com.expensetracker.model.ExpenseWarranty;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ExpenseWarrantyRepository extends JpaRepository<ExpenseWarranty, Integer> {

    long countByExpensesId(Integer expensesId);

    Optional<ExpenseWarranty> findByWarrantyIdAndUserId(Integer warrantyId, String userId);

    List<ExpenseWarranty> findByExpensesIdOrderByEndDateAscWarrantyIdAsc(Integer expensesId);

    /** Each row: the warranty, its expense's name and date. Soonest to end first. */
    @Query("select w, e.expenseName, e.expenseDate from ExpenseWarranty w, Expense e "
            + "where e.expensesId = w.expensesId and w.userId = :userId order by w.endDate, w.warrantyId")
    List<Object[]> listFor(@Param("userId") String userId);

    /** Each row: expense id, number of warranties. */
    @Query("select w.expensesId, count(w) from ExpenseWarranty w where w.expensesId in :expenseIds group by w.expensesId")
    List<Object[]> countsFor(@Param("expenseIds") Collection<Integer> expenseIds);
}
