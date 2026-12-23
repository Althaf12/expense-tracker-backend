package com.expensetracker.service;

import com.expensetracker.dto.BudgetDto.BudgetItem;
import com.expensetracker.dto.BudgetDto.State;
import com.expensetracker.dto.InsightsDto.*;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.model.Expense;
import com.expensetracker.model.ExpenseAdjustment;
import com.expensetracker.model.Income;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.repository.ExpenseAdjustmentRepository;
import com.expensetracker.repository.ExpenseRepository;
import com.expensetracker.repository.IncomeRepository;
import com.expensetracker.repository.TagRepository;
import com.expensetracker.repository.UserExpenseCategoryRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** Plain observations about a month, and a review of a whole year. All amounts are net of completed adjustments. */
@Service
public class InsightsService {

    static final BigDecimal MIN_CHANGE_PERCENT = BigDecimal.valueOf(20);
    static final BigDecimal MIN_CHANGE_AMOUNT = BigDecimal.valueOf(500);
    static final BigDecimal MIN_CHANGE_SHARE = new BigDecimal("0.10");
    static final int MAX_CHANGES = 3;
    static final int TOP = 5;

    private final ExpenseRepository expenses;
    private final ExpenseAdjustmentRepository adjustments;
    private final IncomeRepository incomes;
    private final UserExpenseCategoryRepository categories;
    private final TagRepository tags;
    private final BudgetService budgets;
    private final RecurringService recurring;
    private final Clock clock;

    public InsightsService(ExpenseRepository expenses, ExpenseAdjustmentRepository adjustments, IncomeRepository incomes,
                           UserExpenseCategoryRepository categories, TagRepository tags, BudgetService budgets,
                           RecurringService recurring, Clock clock) {
        this.expenses = expenses;
        this.adjustments = adjustments;
        this.incomes = incomes;
        this.categories = categories;
        this.tags = tags;
        this.budgets = budgets;
        this.recurring = recurring;
        this.clock = clock;
    }

    /** One expense with its net amount. */
    private record Net(Expense expense, BigDecimal amount) {}

    private List<Net> net(String userId, LocalDate from, LocalDate to) {
        List<Expense> list = expenses.findByUserIdAndExpenseDateBetween(userId, from, to);
        if (list.isEmpty()) return List.of();
        Map<Integer, BigDecimal> adjusted = new HashMap<>();
        for (ExpenseAdjustment a : adjustments.findCompletedAdjustmentsForExpenses(list.stream().map(Expense::getExpensesId).toList())) {
            adjusted.merge(a.getExpensesId(), a.getAdjustmentAmount(), BigDecimal::add);
        }
        List<Net> out = new ArrayList<>();
        for (Expense e : list) {
            BigDecimal amount = e.getExpenseAmount() == null ? BigDecimal.ZERO : e.getExpenseAmount();
            out.add(new Net(e, amount.subtract(adjusted.getOrDefault(e.getExpensesId(), BigDecimal.ZERO)).max(BigDecimal.ZERO)));
        }
        return out;
    }

    private Map<Integer, String> categoryNames(String userId) {
        Map<Integer, String> names = new HashMap<>();
        for (UserExpenseCategory c : categories.findByUserIdOrderByUserExpenseCategoryName(userId)) {
            names.put(c.getUserExpenseCategoryId(), c.getUserExpenseCategoryName());
        }
        return names;
    }

    private static BigDecimal total(List<Net> list) {
        return list.stream().map(Net::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Map<Integer, BigDecimal> byCategory(List<Net> list) {
        Map<Integer, BigDecimal> out = new HashMap<>();
        for (Net n : list) out.merge(n.expense().getUserExpenseCategoryId(), n.amount(), BigDecimal::add);
        return out;
    }

    public MonthInsights month(String userId, YearMonth month) {
        List<Net> now = net(userId, month.atDay(1), month.atEndOfMonth());
        YearMonth previous = month.minusMonths(1);
        List<Net> before = net(userId, previous.atDay(1), previous.atEndOfMonth());
        Map<Integer, String> names = categoryNames(userId);
        BigDecimal lastTotal = total(before);

        // A change worth mentioning: at least 20%, and at least ₹500 or a tenth of last month's spending
        Map<Integer, BigDecimal> nowBy = byCategory(now);
        Map<Integer, BigDecimal> beforeBy = byCategory(before);
        List<CategoryChange> changes = new ArrayList<>();
        for (Map.Entry<Integer, BigDecimal> e : beforeBy.entrySet()) {
            BigDecimal last = e.getValue();
            if (last.signum() <= 0) continue;
            BigDecimal current = nowBy.getOrDefault(e.getKey(), BigDecimal.ZERO);
            BigDecimal diff = current.subtract(last).abs();
            BigDecimal percent = current.subtract(last).multiply(BigDecimal.valueOf(100)).divide(last, 0, RoundingMode.HALF_UP);
            boolean bigEnough = diff.compareTo(MIN_CHANGE_AMOUNT) >= 0 || diff.compareTo(lastTotal.multiply(MIN_CHANGE_SHARE)) >= 0;
            if (percent.abs().compareTo(MIN_CHANGE_PERCENT) >= 0 && bigEnough) {
                changes.add(new CategoryChange(e.getKey(), names.get(e.getKey()), current, last, percent.intValue()));
            }
        }
        changes.sort(Comparator.comparing((CategoryChange c) -> c.thisMonth().subtract(c.lastMonth()).abs()).reversed());

        List<BudgetItem> atRisk = budgets.month(userId, month).items().stream()
                .filter(i -> i.state() == State.NEAR || i.state() == State.OVER).toList();
        return new MonthInsights(month.getYear(), month.getMonthValue(), total(now), lastTotal,
                changes.size() > MAX_CHANGES ? changes.subList(0, MAX_CHANGES) : changes,
                merchants(now), biggest(now, names), recurring.list(userId).monthlyTotal(), atRisk);
    }

    /** A past year, or the current one from December 1. */
    public YearReview year(String userId, int year) {
        LocalDate today = LocalDate.now(clock);
        if (year > today.getYear() || (year == today.getYear() && today.getMonthValue() < 12)) {
            throw new BadRequestException("The year in review for " + year + " opens on December 1");
        }
        if (year < 1900) throw new BadRequestException("Choose a year from 1900");
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        List<Net> all = net(userId, from, to);
        Map<Integer, String> names = categoryNames(userId);

        BigDecimal spent = total(all);
        BigDecimal income = incomes.findByUserIdAndReceivedDateBetween(userId, from, to).stream()
                .map(Income::getAmount).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal savedPercent = income.signum() > 0
                ? income.subtract(spent).multiply(BigDecimal.valueOf(100)).divide(income, 1, RoundingMode.HALF_UP) : null;

        List<BigDecimal> monthly = new ArrayList<>(Collections.nCopies(12, BigDecimal.ZERO));
        for (Net n : all) {
            int m = n.expense().getExpenseDate().getMonthValue() - 1;
            monthly.set(m, monthly.get(m).add(n.amount()));
        }
        List<CategoryTotal> ranked = byCategory(all).entrySet().stream()
                .map(e -> new CategoryTotal(e.getKey(), names.get(e.getKey()), e.getValue()))
                .sorted(Comparator.comparing(CategoryTotal::total).reversed()).toList();

        return new YearReview(year, spent, income, savedPercent, all.size(), monthly, ranked, merchants(all),
                biggest(all, names), topTags(userId, all));
    }

    private static List<Merchant> merchants(List<Net> list) {
        Map<String, BigDecimal> totals = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        Map<String, String> display = new HashMap<>();
        for (Net n : list) {
            String name = n.expense().getExpenseName() == null ? "" : n.expense().getExpenseName().trim();
            Optional<String> key = MerchantKeys.of(name);
            String group = key.orElse(name.toUpperCase(Locale.ROOT));
            if (group.isEmpty()) continue;
            display.putIfAbsent(group, key.orElse(name));
            totals.merge(group, n.amount(), BigDecimal::add);
            counts.merge(group, 1, Integer::sum);
        }
        return totals.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .limit(TOP)
                .map(e -> new Merchant(display.get(e.getKey()), e.getValue(), counts.get(e.getKey()))).toList();
    }

    private static ExpenseRef biggest(List<Net> list, Map<Integer, String> names) {
        return list.stream().max(Comparator.comparing(Net::amount))
                .map(n -> new ExpenseRef(n.expense().getExpensesId(), n.expense().getExpenseName(), n.amount(),
                        n.expense().getExpenseDate(), names.get(n.expense().getUserExpenseCategoryId())))
                .orElse(null);
    }

    private List<TagTotal> topTags(String userId, List<Net> all) {
        Map<Integer, BigDecimal> netById = new HashMap<>();
        for (Net n : all) netById.put(n.expense().getExpensesId(), n.amount());
        Map<String, BigDecimal> totals = new HashMap<>();
        Map<String, Integer> counts = new HashMap<>();
        for (Object[] row : tags.taggedExpenses(userId)) {
            BigDecimal amount = netById.get((Integer) row[1]);
            if (amount == null) continue;
            totals.merge((String) row[0], amount, BigDecimal::add);
            counts.merge((String) row[0], 1, Integer::sum);
        }
        return totals.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .limit(TOP)
                .map(e -> new TagTotal(e.getKey(), e.getValue(), counts.get(e.getKey()))).toList();
    }
}
