package com.expensetracker.service;

import com.expensetracker.dto.ExpenseRequest;
import com.expensetracker.dto.RecurringDto.RecurringList;
import com.expensetracker.dto.RecurringDto.RecurringRequest;
import com.expensetracker.dto.RecurringDto.RecurringView;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.exception.ResourceNotFoundException;
import com.expensetracker.model.Expense;
import com.expensetracker.model.RecurringExpense;
import com.expensetracker.model.RecurringExpense.Frequency;
import com.expensetracker.model.RecurringExpense.Type;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.repository.RecurringExpenseRepository;
import com.expensetracker.repository.RecurringPostingRepository;
import com.expensetracker.repository.UserExpenseCategoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

/** Expenses that post themselves (rent, SIP, subscriptions) and the list of them. */
@Service
public class RecurringService {

    private static final Logger logger = LoggerFactory.getLogger(RecurringService.class);
    static final int MAX_PER_USER = 100;
    /** Fifty years of monthly payments */
    static final int MAX_PAYMENTS = 600;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999.99");

    private final RecurringExpenseRepository rules;
    private final RecurringPostingRepository postings;
    private final UserExpenseCategoryRepository categories;
    private final ExpenseService expenseService;
    private final Owned owned;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RecurringService(RecurringExpenseRepository rules, RecurringPostingRepository postings,
                            UserExpenseCategoryRepository categories, ExpenseService expenseService, Owned owned,
                            PlatformTransactionManager transactionManager, Clock clock) {
        this.rules = rules;
        this.postings = postings;
        this.categories = categories;
        this.expenseService = expenseService;
        this.owned = owned;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public RecurringList list(String userId) {
        Map<Integer, String> names = new HashMap<>();
        for (UserExpenseCategory c : categories.findByUserIdOrderByUserExpenseCategoryName(userId)) {
            names.put(c.getUserExpenseCategoryId(), c.getUserExpenseCategoryName());
        }
        LocalDate today = LocalDate.now(clock);
        List<RecurringView> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (RecurringExpense r : rules.findByUserIdOrderByName(userId)) {
            RecurringView v = view(r, names.get(r.getCategoryId()), today);
            items.add(v);
            if (v.nextDate() != null) total = total.add(monthlyExact(r));
        }
        return new RecurringList(items, total.setScale(2, RoundingMode.HALF_UP));
    }

    public RecurringView create(String userId, RecurringRequest req) {
        UserExpenseCategory c = owned.category(userId, req.categoryId());
        validate(req);
        if (rules.countByUserId(userId) >= MAX_PER_USER) {
            throw new BadRequestException("You can have at most " + MAX_PER_USER + " recurring expenses");
        }
        RecurringExpense r = new RecurringExpense();
        r.setUserId(userId);
        r.setCreatedAt(LocalDateTime.now(clock));
        apply(r, req);
        return view(rules.save(r), c.getUserExpenseCategoryName(), LocalDate.now(clock));
    }

    public RecurringView update(String userId, Integer id, RecurringRequest req) {
        RecurringExpense r = rules.findByRecurringIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Recurring expense not found"));
        UserExpenseCategory c = owned.category(userId, req.categoryId());
        validate(req);
        apply(r, req);
        return view(rules.save(r), c.getUserExpenseCategoryName(), LocalDate.now(clock));
    }

    /** Expenses it already posted stay. */
    public void delete(String userId, Integer id) {
        RecurringExpense r = rules.findByRecurringIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Recurring expense not found"));
        rules.delete(r);
    }

    /** Marked as paid on the day it is due: adds it now, so the end of the day skips it. Paying twice adds it once. */
    public RecurringView pay(String userId, Integer id) {
        RecurringExpense r = rules.findByRecurringIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Recurring expense not found"));
        LocalDate today = LocalDate.now(clock);
        if (!r.isActive() || RecurrenceDates.due(r, today, today).isEmpty()) {
            throw new BadRequestException(r.getName() + " is not due today");
        }
        tx.execute(s -> post(r, today));
        String category = categories.findById(r.getCategoryId()).map(UserExpenseCategory::getUserExpenseCategoryName).orElse(null);
        return view(r, category, today);
    }

    /**
     * Posts every occurrence due up to {@code today} that has not been posted, for every user. A rule never
     * posts for days before it was created or last edited (so resuming does not fill the paused weeks), and a
     * posting whose expense was deleted is never posted again. Returns the number of expenses added.
     */
    public int postDue(LocalDate today) {
        int added = 0;
        for (RecurringExpense r : rules.findByActiveTrue()) {
            LocalDate from = r.getStartDate();
            LocalDate since = (r.getUpdatedAt() != null ? r.getUpdatedAt() : r.getCreatedAt()).toLocalDate();
            if (since.isAfter(from)) from = since;
            List<LocalDate> due = RecurrenceDates.due(r, from, today);
            if (due.isEmpty()) continue;
            Set<LocalDate> done = new HashSet<>(postings.postedBetween(r.getRecurringId(), due.get(0), due.get(due.size() - 1)));
            for (LocalDate date : due) {
                if (done.contains(date)) continue;
                try {
                    Boolean posted = tx.execute(s -> post(r, date));
                    if (Boolean.TRUE.equals(posted)) added++;
                } catch (Exception e) {
                    logger.warn("Recurring expense {} could not post for {}: {}", r.getRecurringId(), date, e.getMessage());
                }
            }
        }
        if (added > 0) logger.info("Recurring expenses posted: {}", added);
        return added;
    }

    /** A payment of a recurring expense that is not in the expenses yet. */
    public record Unposted(Integer recurringId, String name, Integer categoryId, LocalDate date) {}

    /** The payment of exactly this amount, due within {@code days} of the day, that has not been posted yet. */
    public List<Unposted> unposted(String userId, java.math.BigDecimal amount, LocalDate day, int days) {
        List<Unposted> out = new ArrayList<>();
        for (RecurringExpense r : rules.findByUserIdOrderByName(userId)) {
            if (!r.isActive() || r.getAmount().compareTo(amount) != 0) continue;
            LocalDate since = (r.getUpdatedAt() != null ? r.getUpdatedAt() : r.getCreatedAt()).toLocalDate();
            LocalDate from = since.isAfter(day.minusDays(days)) ? since : day.minusDays(days);
            LocalDate to = day.plusDays(days);
            List<LocalDate> posted = postings.postedBetween(r.getRecurringId(), from, to);
            for (LocalDate due : RecurrenceDates.due(r, from, to)) {
                if (!posted.contains(due)) out.add(new Unposted(r.getRecurringId(), r.getName(), r.getCategoryId(), due));
            }
        }
        return out;
    }

    /** Marks an occurrence as paid by an expense that exists already, so that it is not added again. */
    public boolean paidBy(Integer recurringId, LocalDate date, Integer expenseId) {
        if (postings.claim(recurringId, date) == 0) return false;
        postings.attach(recurringId, date, expenseId);
        return true;
    }

    private boolean post(RecurringExpense r, LocalDate date) {
        if (postings.claim(r.getRecurringId(), date) == 0) return false;
        ExpenseRequest req = new ExpenseRequest();
        req.setUserId(r.getUserId());
        req.setExpenseName(r.getName());
        req.setExpenseAmount(r.getAmount());
        req.setUserExpenseCategoryId(r.getCategoryId());
        req.setExpenseDate(date);
        Expense saved = expenseService.addExpense(req);
        postings.attach(r.getRecurringId(), date, saved.getExpensesId());
        return true;
    }

    static BigDecimal monthlyExact(RecurringExpense r) {
        return switch (r.getFrequency()) {
            case MONTHLY -> r.getAmount();
            case WEEKLY -> r.getAmount().multiply(BigDecimal.valueOf(52)).divide(BigDecimal.valueOf(12), 6, RoundingMode.HALF_UP);
            case YEARLY -> r.getAmount().divide(BigDecimal.valueOf(12), 6, RoundingMode.HALF_UP);
        };
    }

    private RecurringView view(RecurringExpense r, String categoryName, LocalDate today) {
        // A paused rule stands still on the day it was paused, so its payments are not used up meanwhile
        LocalDate from = firstUnposted(r, r.isActive() ? today : r.getUpdatedAt().toLocalDate());
        LocalDate next = RecurrenceDates.next(r, from.minusDays(1));
        YearMonth nextMonth = YearMonth.from(today).plusMonths(1);
        List<LocalDate> nextMonthDates = r.isActive()
                ? RecurrenceDates.due(r, nextMonth.atDay(1), nextMonth.atEndOfMonth()) : List.of();
        return new RecurringView(r.getRecurringId(), r.getName(), r.getAmount(), r.getCategoryId(), categoryName,
                r.getFrequency(), r.getDayOfMonth(), r.getDayOfWeek(), r.getMonthOfYear(), r.getStartDate(),
                r.getEndDate(), r.isActive(), r.isActive() ? next : null,
                monthlyExact(r).setScale(2, RoundingMode.HALF_UP), r.getType(), paymentsLeft(r, from), nextMonthDates);
    }

    /** The given day, or the day after the payments from it on that are in the expenses already (a bank can take one early). */
    private LocalDate firstUnposted(RecurringExpense r, LocalDate day) {
        if (r.getRecurringId() == null) return day;
        LocalDate from = day;
        for (LocalDate posted : postings.postedBetween(r.getRecurringId(), day, day.plusDays(31)).stream().sorted().toList()) {
            if (!posted.equals(RecurrenceDates.next(r, from.minusDays(1)))) break;
            from = posted.plusDays(1);
        }
        return from;
    }

    /** Null without an end date, or with one too far away to be a number of payments. */
    private static Integer paymentsLeft(RecurringExpense r, LocalDate from) {
        if (r.getEndDate() == null || r.getEndDate().isAfter(from.plusYears(100))) return null;
        return RecurrenceDates.due(r, from, r.getEndDate()).size();
    }

    private void apply(RecurringExpense r, RecurringRequest req) {
        r.setName(req.name().trim().replaceAll("\\s+", " "));
        r.setAmount(req.amount().setScale(2, RoundingMode.HALF_UP));
        r.setCategoryId(req.categoryId());
        r.setFrequency(req.frequency());
        r.setDayOfMonth(req.frequency() == Frequency.WEEKLY ? null : req.dayOfMonth());
        r.setDayOfWeek(req.frequency() == Frequency.WEEKLY ? req.dayOfWeek() : null);
        r.setMonthOfYear(req.frequency() == Frequency.YEARLY ? req.monthOfYear() : null);
        r.setStartDate(req.startDate());
        if (req.type() != null) r.setType(req.type());
        r.setEndDate(req.paymentsLeft() == null ? req.endDate()
                : RecurrenceDates.nth(r, firstUnposted(r, LocalDate.now(clock)), req.paymentsLeft()));
        r.setActive(req.active() == null || req.active());
        r.setUpdatedAt(LocalDateTime.now(clock));
    }

    private static void validate(RecurringRequest req) {
        if (req.name() == null || req.name().isBlank()) throw new BadRequestException("Give the recurring expense a name");
        if (req.name().trim().length() > 100) throw new BadRequestException("The name can be at most 100 characters");
        if (req.amount() == null || req.amount().signum() <= 0) throw new BadRequestException("The amount must be more than zero");
        if (req.amount().compareTo(MAX_AMOUNT) > 0) throw new BadRequestException("That amount is too large");
        if (req.frequency() == null) throw new BadRequestException("Choose monthly, weekly or yearly");
        if (req.startDate() == null) throw new BadRequestException("A start date is required");
        if (req.paymentsLeft() != null && (req.paymentsLeft() < 1 || req.paymentsLeft() > MAX_PAYMENTS)) {
            throw new BadRequestException("The number of payments left must be from 1 to " + MAX_PAYMENTS);
        }
        if (req.paymentsLeft() == null && req.endDate() != null && req.endDate().isBefore(req.startDate())) {
            throw new BadRequestException("The end date cannot be before the start date");
        }
        switch (req.frequency()) {
            case WEEKLY -> {
                if (req.dayOfWeek() == null || req.dayOfWeek() < 1 || req.dayOfWeek() > 7) {
                    throw new BadRequestException("Choose a weekday");
                }
            }
            case MONTHLY -> {
                if (req.dayOfMonth() == null || req.dayOfMonth() < 1 || req.dayOfMonth() > 31) {
                    throw new BadRequestException("Choose a day of the month from 1 to 31");
                }
            }
            case YEARLY -> {
                if (req.monthOfYear() == null || req.monthOfYear() < 1 || req.monthOfYear() > 12 || req.dayOfMonth() == null
                        || req.dayOfMonth() < 1 || req.dayOfMonth() > YearMonth.of(2028, req.monthOfYear()).lengthOfMonth()) {
                    throw new BadRequestException("Choose a date that exists");
                }
            }
        }
    }
}
