package com.expensetracker.service;

import com.expensetracker.dto.WarrantyDto.WarrantyRequest;
import com.expensetracker.dto.WarrantyDto.WarrantyView;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.exception.ResourceNotFoundException;
import com.expensetracker.model.Expense;
import com.expensetracker.model.ExpenseWarranty;
import com.expensetracker.repository.ExpenseWarrantyRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/** When the warranties of the things bought run out. One expense can cover several products. */
@Service
public class WarrantyService {

    static final int MAX_PER_EXPENSE = 10;
    private static final LocalDate LATEST = LocalDate.of(2100, 12, 31);

    private final ExpenseWarrantyRepository warranties;
    private final ReceiptService receipts;
    private final Owned owned;
    private final Clock clock;

    public WarrantyService(ExpenseWarrantyRepository warranties, ReceiptService receipts, Owned owned, Clock clock) {
        this.warranties = warranties;
        this.receipts = receipts;
        this.owned = owned;
        this.clock = clock;
    }

    /** Every warranty of the user's, the soonest to end first. */
    @Transactional(readOnly = true)
    public List<WarrantyView> list(String userId) {
        List<Object[]> rows = warranties.listFor(userId);
        Map<Integer, Integer> counts = receipts.countsFor(rows.stream().map(r -> ((ExpenseWarranty) r[0]).getExpensesId()).distinct().toList());
        return rows.stream().map(r -> {
            ExpenseWarranty w = (ExpenseWarranty) r[0];
            return new WarrantyView(w.getWarrantyId(), w.getExpensesId(), w.getProduct(), w.getEndDate(),
                    (String) r[1], (LocalDate) r[2], counts.getOrDefault(w.getExpensesId(), 0));
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<WarrantyView> listOf(String userId, Integer expenseId) {
        Expense e = owned.expense(userId, expenseId);
        int count = attachments(expenseId);
        return warranties.findByExpensesIdOrderByEndDateAscWarrantyIdAsc(expenseId).stream().map(w -> view(w, e, count)).toList();
    }

    @Transactional
    @CacheEvict(cacheNames = "expenses", allEntries = true)
    public WarrantyView add(String userId, Integer expenseId, WarrantyRequest req) {
        Expense e = owned.expense(userId, expenseId);
        if (warranties.countByExpensesId(expenseId) >= MAX_PER_EXPENSE) {
            throw new BadRequestException("An expense can have at most " + MAX_PER_EXPENSE + " warranties");
        }
        ExpenseWarranty w = new ExpenseWarranty();
        w.setExpensesId(expenseId);
        w.setUserId(userId);
        w.setCreatedAt(LocalDateTime.now(clock));
        apply(w, e, req);
        return view(warranties.save(w), e, attachments(expenseId));
    }

    @Transactional
    public WarrantyView update(String userId, Integer warrantyId, WarrantyRequest req) {
        ExpenseWarranty w = find(userId, warrantyId);
        Expense e = owned.expense(userId, w.getExpensesId());
        apply(w, e, req);
        return view(warranties.save(w), e, attachments(w.getExpensesId()));
    }

    @Transactional
    @CacheEvict(cacheNames = "expenses", allEntries = true)
    public void delete(String userId, Integer warrantyId) {
        warranties.delete(find(userId, warrantyId));
    }

    /** Number of warranties per expense; expenses without any are absent. */
    public Map<Integer, Integer> countsFor(Collection<Integer> expenseIds) {
        if (expenseIds == null || expenseIds.isEmpty()) return Map.of();
        Map<Integer, Integer> out = new HashMap<>();
        for (Object[] row : warranties.countsFor(expenseIds)) out.put((Integer) row[0], ((Long) row[1]).intValue());
        return out;
    }

    private ExpenseWarranty find(String userId, Integer warrantyId) {
        return warranties.findByWarrantyIdAndUserId(warrantyId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Warranty not found"));
    }

    private int attachments(Integer expenseId) {
        return receipts.countsFor(List.of(expenseId)).getOrDefault(expenseId, 0);
    }

    private static WarrantyView view(ExpenseWarranty w, Expense e, int attachments) {
        return new WarrantyView(w.getWarrantyId(), w.getExpensesId(), w.getProduct(), w.getEndDate(),
                e.getExpenseName(), e.getExpenseDate(), attachments);
    }

    private void apply(ExpenseWarranty w, Expense e, WarrantyRequest req) {
        if (req == null || req.endDate() == null) throw new BadRequestException("Enter the date the warranty ends");
        if (e.getExpenseDate() != null && req.endDate().isBefore(e.getExpenseDate())) {
            throw new BadRequestException("The warranty cannot end before the day it was bought");
        }
        if (req.endDate().isAfter(LATEST)) throw new BadRequestException("Check the year of the warranty's end date");
        String product = req.product() == null || req.product().isBlank() ? e.getExpenseName() : req.product();
        product = product == null ? "" : product.trim().replaceAll("\\s+", " ");
        if (product.isEmpty()) throw new BadRequestException("Name the product the warranty is for");
        boolean given = req.product() != null && !req.product().isBlank();
        if (product.length() > 100) {
            if (given) throw new BadRequestException("The product name can be at most 100 characters");
            product = product.substring(0, 100).trim();
        }
        w.setProduct(product);
        w.setEndDate(req.endDate());
        w.setUpdatedAt(LocalDateTime.now(clock));
    }
}
