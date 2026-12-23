package com.expensetracker.service;

import com.expensetracker.dto.BudgetDto.BudgetItem;
import com.expensetracker.dto.BudgetDto.BudgetMonth;
import com.expensetracker.dto.BudgetDto.State;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.model.Budget;
import com.expensetracker.model.Expense;
import com.expensetracker.model.ExpenseAdjustment;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.model.UserExpenses;
import com.expensetracker.repository.BudgetRepository;
import com.expensetracker.repository.ExpenseAdjustmentRepository;
import com.expensetracker.repository.ExpenseRepository;
import com.expensetracker.repository.UserExpenseCategoryRepository;
import com.expensetracker.repository.UserExpensesRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

/** Standing monthly limits per category, compared with what was spent in a calendar month. */
@Service
public class BudgetService {

    private static final BigDecimal NEAR = new BigDecimal("0.80");
    private static final BigDecimal MAX = new BigDecimal("99999999.99");

    private final BudgetRepository budgets;
    private final UserExpenseCategoryRepository categories;
    private final ExpenseRepository expenses;
    private final ExpenseAdjustmentRepository adjustments;
    private final UserExpensesRepository planned;
    private final Owned owned;
    private final Clock clock;

    public BudgetService(BudgetRepository budgets, UserExpenseCategoryRepository categories, ExpenseRepository expenses,
                         ExpenseAdjustmentRepository adjustments, UserExpensesRepository planned, Owned owned, Clock clock) {
        this.budgets = budgets;
        this.categories = categories;
        this.expenses = expenses;
        this.adjustments = adjustments;
        this.planned = planned;
        this.owned = owned;
        this.clock = clock;
    }

    public static State state(BigDecimal limit, BigDecimal spent) {
        if (limit == null || limit.signum() <= 0) return State.NONE;
        if (spent.compareTo(limit) >= 0) return State.OVER;
        if (spent.compareTo(limit.multiply(NEAR)) >= 0) return State.NEAR;
        return State.OK;
    }

    /** Every active category of the user, by name, with its budget (if any) and net spend in the month. */
    public BudgetMonth month(String userId, YearMonth month) {
        Map<Integer, BigDecimal> limits = new HashMap<>();
        for (Budget b : budgets.findByUserId(userId)) limits.put(b.getCategoryId(), b.getAmount());
        Map<Integer, BigDecimal> spent = netSpentByCategory(userId, month);
        Map<Integer, BigDecimal> suggested = new HashMap<>();
        for (UserExpenses p : planned.findByUserIdAndStatusOrderByUserExpenseName(userId, "A")) {
            if (p.getAmount() != null) suggested.merge(p.getUserExpenseCategoryId(), p.getAmount(), BigDecimal::add);
        }

        List<BudgetItem> items = new ArrayList<>();
        BigDecimal totalLimit = BigDecimal.ZERO;
        BigDecimal totalSpent = BigDecimal.ZERO;
        for (UserExpenseCategory c : categories.findByUserIdAndStatusOrderByUserExpenseCategoryName(userId, "A")) {
            Integer id = c.getUserExpenseCategoryId();
            BigDecimal limit = limits.get(id);
            BigDecimal s = spent.getOrDefault(id, BigDecimal.ZERO);
            items.add(new BudgetItem(id, c.getUserExpenseCategoryName(), limit, s, suggested.get(id), state(limit, s)));
            if (limit != null) {
                totalLimit = totalLimit.add(limit);
                totalSpent = totalSpent.add(s);
            }
        }
        return new BudgetMonth(month.getYear(), month.getMonthValue(), items, totalLimit, totalSpent);
    }

    /** Net of completed adjustments, never below zero per expense: the same figure the expense list shows. */
    public Map<Integer, BigDecimal> netSpentByCategory(String userId, YearMonth month) {
        List<Expense> list = expenses.findByUserIdAndExpenseDateBetween(userId, month.atDay(1), month.atEndOfMonth());
        if (list.isEmpty()) return Map.of();
        List<Integer> ids = list.stream().map(Expense::getExpensesId).toList();
        Map<Integer, BigDecimal> adjusted = new HashMap<>();
        for (ExpenseAdjustment a : adjustments.findCompletedAdjustmentsForExpenses(ids)) {
            adjusted.merge(a.getExpensesId(), a.getAdjustmentAmount(), BigDecimal::add);
        }
        Map<Integer, BigDecimal> out = new HashMap<>();
        for (Expense e : list) {
            BigDecimal amount = e.getExpenseAmount() == null ? BigDecimal.ZERO : e.getExpenseAmount();
            BigDecimal net = amount.subtract(adjusted.getOrDefault(e.getExpensesId(), BigDecimal.ZERO)).max(BigDecimal.ZERO);
            out.merge(e.getUserExpenseCategoryId(), net, BigDecimal::add);
        }
        return out;
    }

    @Transactional
    public BudgetItem set(String userId, Integer categoryId, BigDecimal amount) {
        UserExpenseCategory c = owned.category(userId, categoryId);
        if (amount == null || amount.signum() <= 0) throw new BadRequestException("A budget must be more than zero");
        if (amount.compareTo(MAX) > 0) throw new BadRequestException("That budget is too large");
        Budget b = budgets.findByUserIdAndCategoryId(userId, categoryId).orElseGet(() -> {
            Budget n = new Budget();
            n.setUserId(userId);
            n.setCategoryId(categoryId);
            return n;
        });
        b.setAmount(amount.setScale(2, java.math.RoundingMode.HALF_UP));
        b.setUpdatedAt(LocalDateTime.now(clock));
        budgets.save(b);
        BigDecimal spent = netSpentByCategory(userId, YearMonth.now(clock)).getOrDefault(categoryId, BigDecimal.ZERO);
        Integer cid = c.getUserExpenseCategoryId();
        BigDecimal suggested = planned.findByUserIdAndStatusAndUserExpenseCategoryId(userId, "A", cid).stream()
                .map(UserExpenses::getAmount).filter(Objects::nonNull).reduce(BigDecimal::add).orElse(null);
        return new BudgetItem(cid, c.getUserExpenseCategoryName(), b.getAmount(), spent, suggested, state(b.getAmount(), spent));
    }

    @Transactional
    public void remove(String userId, Integer categoryId) {
        owned.category(userId, categoryId);
        budgets.findByUserIdAndCategoryId(userId, categoryId).ifPresent(budgets::delete);
    }
}
