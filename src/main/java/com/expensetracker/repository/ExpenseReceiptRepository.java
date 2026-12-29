package com.expensetracker.repository;

import com.expensetracker.model.ExpenseReceipt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Listing queries select columns, never the bytes. */
public interface ExpenseReceiptRepository extends JpaRepository<ExpenseReceipt, Integer> {

    long countByExpensesId(Integer expensesId);

    Optional<ExpenseReceipt> findByReceiptIdAndUserId(Integer receiptId, String userId);

    /** Each row: id, expense id, kind, content type, size, created at. */
    @Query("select r.receiptId, r.expensesId, r.kind, r.contentType, r.sizeBytes, r.createdAt from ExpenseReceipt r "
            + "where r.expensesId = :expenseId order by r.receiptId")
    List<Object[]> listFor(@Param("expenseId") Integer expenseId);

    /** Each row: expense id, number of receipts. */
    @Query("select r.expensesId, count(r) from ExpenseReceipt r where r.expensesId in :expenseIds group by r.expensesId")
    List<Object[]> countsFor(@Param("expenseIds") Collection<Integer> expenseIds);

    /** Deletes without loading the bytes; returns 0 when the receipt is not the user's. */
    @Modifying
    @Query("delete from ExpenseReceipt r where r.receiptId = :receiptId and r.userId = :userId")
    int deleteOwned(@Param("receiptId") Integer receiptId, @Param("userId") String userId);
}
