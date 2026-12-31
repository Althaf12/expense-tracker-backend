package com.expensetracker.service;

import com.expensetracker.dto.ExpensePageRequest;
import com.expensetracker.dto.ExpenseRequest;
import com.expensetracker.dto.ExpenseResponse;
import com.expensetracker.model.Expense;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.repository.ExpenseAdjustmentRepository;
import com.expensetracker.repository.ExpenseRepository;
import com.expensetracker.specification.ExpenseSpecification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;
import com.expensetracker.util.Constants;
import org.springframework.data.domain.Sort;

@CacheConfig(cacheNames = "expenses")
@Service
public class ExpenseService {

    private static final Logger logger = LoggerFactory.getLogger(ExpenseService.class);

    /**
     * Primary sort: newest expense date first.
     * Secondary sort: highest ID first — guarantees a stable total order when
     * multiple expenses share the same date, preventing duplicate or missing
     * rows across paginated result pages.
     */
    private static final Sort DATE_DESC = Sort.by(Sort.Direction.DESC, "expenseDate")
                                              .and(Sort.by(Sort.Direction.DESC, "expensesId"));

    private final ExpenseRepository expenseRepository;
    private final UserExpenseCategoryService userExpenseCategoryService;
    private final ExpenseAdjustmentRepository adjustmentRepository;
    private final ClosingBalanceService closingBalanceService;
    private final TagService tagService;
    private final ReceiptService receiptService;
    private final WarrantyService warrantyService;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final com.expensetracker.repository.RecurringPostingRepository postings;

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    @Autowired
    public ExpenseService(ExpenseRepository expenseRepository,
                          UserExpenseCategoryService userExpenseCategoryService,
                          ExpenseAdjustmentRepository adjustmentRepository,
                          ClosingBalanceService closingBalanceService,
                          TagService tagService,
                          ReceiptService receiptService,
                          WarrantyService warrantyService,
                          org.springframework.context.ApplicationEventPublisher events,
                          com.expensetracker.repository.RecurringPostingRepository postings) {
        this.expenseRepository = expenseRepository;
        this.userExpenseCategoryService = userExpenseCategoryService;
        this.adjustmentRepository = adjustmentRepository;
        this.closingBalanceService = closingBalanceService;
        this.tagService = tagService;
        this.receiptService = receiptService;
        this.warrantyService = warrantyService;
        this.events = events;
        this.postings = postings;
    }

    public List<Expense> getExpensesByUserId(String userId) {
        return expenseRepository.findByUserIdOrderByExpenseDateDescExpensesIdDesc(userId);
    }

    @Cacheable(key = "#userId")
    public List<ExpenseResponse> getExpenseResponsesByUserId(String userId) {
        List<Expense> list = getExpensesByUserId(userId);
        return mapToResponses(list);
    }

    public List<Expense> getExpensesByUserIdAndDateRange(String userId, LocalDate start, LocalDate end) {
        return expenseRepository.findByUserIdAndExpenseDateBetweenOrderByExpenseDateDescExpensesIdDesc(userId, start, end);
    }

    @Cacheable(key = "#userId + ':' + #start + ':' + #end")
    public List<ExpenseResponse> getExpenseResponsesByUserIdAndDateRange(String userId, LocalDate start, LocalDate end) {
        List<Expense> list = getExpensesByUserIdAndDateRange(userId, start, end);
        return mapToResponses(list);
    }

    public List<Expense> getExpensesByUserIdForMonth(String userId, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        return getExpensesByUserIdAndDateRange(userId, start, end);
    }

    @Cacheable(key = "#userId + ':' + #year + ':' + #month")
    public List<ExpenseResponse> getExpenseResponsesByUserIdForMonth(String userId, int year, int month) {
        List<Expense> list = getExpensesByUserIdForMonth(userId, year, month);
        return mapToResponses(list);
    }

    public List<Expense> getExpensesByUserIdForYear(String userId, int year) {
        LocalDate start = LocalDate.of(year, 1, 1);
        LocalDate end = LocalDate.of(year, 12, 31);
        return getExpensesByUserIdAndDateRange(userId, start, end);
    }

    @Cacheable(key = "#userId + ':' + #year")
    public List<ExpenseResponse> getExpenseResponsesByUserIdForYear(String userId, int year) {
        List<Expense> list = getExpensesByUserIdForYear(userId, year);
        return mapToResponses(list);
    }

    public Page<ExpenseResponse> getExpenseResponsesByUserId(String userId, int page, int size) {
        if (!Constants.ALLOWED_PAGE_SIZES.contains(size)) throw new IllegalArgumentException("invalid page size");
        PageRequest pr = PageRequest.of(Math.max(0, page), size, DATE_DESC);
        Page<Expense> p = expenseRepository.findByUserId(userId, pr);
        List<ExpenseResponse> content = mapToResponses(p.getContent());
        return new PageImpl<>(content, pr, p.getTotalElements());
    }

    @Cacheable(key = "#userId + ':' + #start + ':' + #end + ':' + #page + ':' + #size")
    public Page<ExpenseResponse> getExpenseResponsesByUserIdAndDateRange(String userId, LocalDate start, LocalDate end, int page, int size) {
        if (!Constants.ALLOWED_PAGE_SIZES.contains(size)) throw new IllegalArgumentException("invalid page size");
        PageRequest pr = PageRequest.of(Math.max(0, page), size, DATE_DESC);
        Page<Expense> p = expenseRepository.findByUserIdAndExpenseDateBetween(userId, start, end, pr);
        List<ExpenseResponse> content = mapToResponses(p.getContent());
        return new PageImpl<>(content, pr, p.getTotalElements());
    }

    public Page<ExpenseResponse> getExpenseResponsesByUserIdForMonth(String userId, int year, int month, int page, int size) {
        if (!Constants.ALLOWED_PAGE_SIZES.contains(size)) throw new IllegalArgumentException("invalid page size");
        YearMonth ym = YearMonth.of(year, month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        return getExpenseResponsesByUserIdAndDateRange(userId, start, end, page, size);
    }

    /** The month's spending, each expense net of its completed adjustments (refunds, cashback). */
    public BigDecimal getTotalExpenseAmountForMonth(String userId, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        return getFilteredTotal(userId, ym.atDay(1), ym.atEndOfMonth(), new ExpensePageRequest());
    }

    public Page<ExpenseResponse> getExpenseResponsesByUserIdForYear(String userId, int year, int page, int size) {
        if (!Constants.ALLOWED_PAGE_SIZES.contains(size)) throw new IllegalArgumentException("invalid page size");
        LocalDate start = LocalDate.of(year, 1, 1);
        LocalDate end = LocalDate.of(year, 12, 31);
        return getExpenseResponsesByUserIdAndDateRange(userId, start, end, page, size);
    }

    // ── Filtered + sorted paged query (bypasses cache — too many key combinations) ──

    /**
     * Returns a page of {@link ExpenseResponse} objects applying optional
     * server-side filtering and sorting from the given {@link ExpensePageRequest}.
     *
     * <p>The caller is responsible for computing {@code dateStart}/{@code dateEnd}
     * from the appropriate endpoint semantics (/range, /month, /year, /all).
     * Pass {@code null}/{@code null} to query across all dates.
     *
     * <p>This method is intentionally NOT cached because the combination of
     * filter/sort keys is unbounded.
     */
    public Page<ExpenseResponse> getFilteredExpenses(
            String userId,
            LocalDate dateStart,
            LocalDate dateEnd,
            ExpensePageRequest req) {

        int page = req.getPage() != null ? Math.max(0, req.getPage()) : 0;
        int size = req.getSize() != null ? req.getSize() : 10;

        Sort sort = buildExpenseSort(req.getSortBy(), req.getSortDir());
        PageRequest pr = PageRequest.of(page, size, sort);

        Page<Expense> p = expenseRepository.findAll(filterSpec(userId, dateStart, dateEnd, req), pr);
        List<ExpenseResponse> content = mapToResponses(p.getContent());
        return new PageImpl<>(content, pr, p.getTotalElements());
    }

    /**
     * Total of every expense the same filters match, across all pages: each one net of its
     * completed adjustments and never below zero, as the analytics totals count it.
     * Reads only ids and amounts.
     */
    public BigDecimal getFilteredTotal(String userId, LocalDate dateStart, LocalDate dateEnd, ExpensePageRequest req) {
        org.springframework.data.jpa.domain.Specification<Expense> spec = filterSpec(userId, dateStart, dateEnd, req);
        jakarta.persistence.criteria.CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        jakarta.persistence.criteria.CriteriaQuery<Object[]> q = cb.createQuery(Object[].class);
        jakarta.persistence.criteria.Root<Expense> root = q.from(Expense.class);
        q.multiselect(root.get("expensesId"), root.get("expenseAmount"));
        jakarta.persistence.criteria.Predicate where = spec.toPredicate(root, q, cb);
        if (where != null) q.where(where);
        List<Object[]> rows = entityManager.createQuery(q).getResultList();

        Map<Integer, BigDecimal> amounts = new HashMap<>();
        for (Object[] row : rows) {
            amounts.put((Integer) row[0], row[1] != null ? (BigDecimal) row[1] : BigDecimal.ZERO);
        }
        Map<Integer, BigDecimal> adjustments = new HashMap<>();
        List<Integer> ids = new ArrayList<>(amounts.keySet());
        for (int from = 0; from < ids.size(); from += 1000) {
            adjustments.putAll(getCompletedAdjustmentsMap(ids.subList(from, Math.min(ids.size(), from + 1000))));
        }
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Integer, BigDecimal> e : amounts.entrySet()) {
            BigDecimal net = e.getValue().subtract(adjustments.getOrDefault(e.getKey(), BigDecimal.ZERO));
            total = total.add(net.max(BigDecimal.ZERO));
        }
        return total;
    }

    private org.springframework.data.jpa.domain.Specification<Expense> filterSpec(
            String userId, LocalDate dateStart, LocalDate dateEnd, ExpensePageRequest req) {
        org.springframework.data.jpa.domain.Specification<Expense> spec =
                ExpenseSpecification.build(
                        userId, dateStart, dateEnd,
                        req.getFilterName(), req.getFilterCategory(),
                        req.getFilterAmountOp(), req.getFilterAmountValue(),
                        req.getFilterDateType(), req.getFilterDateValue());

        if (req.getFilterTag() != null && !req.getFilterTag().isBlank()) {
            spec = spec.and(ExpenseSpecification.hasTag(req.getFilterTag()));
        }
        if (req.getFilterHasReceipt() != null) {
            spec = spec.and(ExpenseSpecification.hasReceipt(req.getFilterHasReceipt()));
        }
        return spec;
    }

    /**
     * Builds a {@link Sort} for expense queries.
     *
     * <p>Accepted {@code sortBy} values (case-insensitive):
     * {@code expenseName}, {@code expenseAmount}, {@code expenseDate}, {@code categoryName}.
     * Falls back to {@link #DATE_DESC} when {@code sortBy} is null or unrecognised.
     *
     * <p>A stable secondary sort on {@code expensesId DESC} is always appended to
     * avoid duplicate or missing rows when multiple expenses share the same primary sort value.
     */
    private Sort buildExpenseSort(String sortBy, String sortDir) {
        if (sortBy == null || sortBy.isBlank()) {
            return DATE_DESC;
        }
        Sort.Direction dir = "ASC".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        String prop = switch (sortBy.toLowerCase()) {
            case "expensename",   "name"         -> "expenseName";
            case "expenseamount", "amount"        -> "expenseAmount";
            case "expensedate",   "date"          -> "expenseDate";
            case "categoryname",  "category"      -> "categoryEntity.userExpenseCategoryName";
            default                               -> "expenseDate";
        };
        return Sort.by(dir, prop).and(Sort.by(Sort.Direction.DESC, "expensesId"));
    }

    private List<ExpenseResponse> mapToResponses(List<Expense> list) {
        if (list == null || list.isEmpty()) {
            return new ArrayList<>();
        }

        // Collect expense IDs for batch fetching adjustments
        List<Integer> expenseIds = list.stream()
                .map(Expense::getExpensesId)
                .collect(Collectors.toList());

        // Batch fetch completed adjustments for all expenses
        Map<Integer, BigDecimal> adjustmentsMap = getCompletedAdjustmentsMap(expenseIds);
        Map<Integer, List<String>> tagsMap = tagService.tagsFor(expenseIds);
        Map<Integer, Integer> receiptCounts = receiptService.countsFor(expenseIds);
        Map<Integer, Integer> warrantyCounts = warrantyService.countsFor(expenseIds);
        Set<Integer> recurringIds = new HashSet<>(postings.postedAmong(expenseIds));

        List<ExpenseResponse> resp = new ArrayList<>();
        for (Expense e : list) {
            ExpenseResponse r = new ExpenseResponse();
            r.setExpensesId(e.getExpensesId());
            r.setUserId(e.getUserId());
            r.setExpenseName(e.getExpenseName());
            r.setExpenseAmount(e.getExpenseAmount());
            r.setLastUpdateTmstp(e.getLastUpdateTmstp());
            r.setExpenseDate(e.getExpenseDate());

            // resolve category name
            String catName = null;
            if (e.getUserExpenseCategoryId() != null) {
                Optional<UserExpenseCategory> catOpt = userExpenseCategoryService.findById(e.getUserExpenseCategoryId());
                if (catOpt.isPresent()) catName = catOpt.get().getUserExpenseCategoryName();
            }
            r.setUserExpenseCategoryName(catName);

            // Calculate net expense amount after adjustments
            BigDecimal totalAdj = adjustmentsMap.getOrDefault(e.getExpensesId(), BigDecimal.ZERO);
            r.setTotalAdjustments(totalAdj);

            BigDecimal expAmt = e.getExpenseAmount() != null ? e.getExpenseAmount() : BigDecimal.ZERO;
            BigDecimal netAmount = expAmt.subtract(totalAdj);
            r.setNetExpenseAmount(netAmount.max(BigDecimal.ZERO)); // Net amount cannot be negative

            r.setTags(new ArrayList<>(tagsMap.getOrDefault(e.getExpensesId(), List.of())));
            r.setReceiptCount(receiptCounts.getOrDefault(e.getExpensesId(), 0));
            r.setWarrantyCount(warrantyCounts.getOrDefault(e.getExpensesId(), 0));
            r.setRecurring(recurringIds.contains(e.getExpensesId()));

            resp.add(r);
        }
        return resp;
    }

    /**
     * Get a map of expense ID to total completed adjustment amount.
     */
    private Map<Integer, BigDecimal> getCompletedAdjustmentsMap(List<Integer> expenseIds) {
        if (expenseIds == null || expenseIds.isEmpty()) {
            return Collections.emptyMap();
        }
        return adjustmentRepository.findCompletedAdjustmentsForExpenses(expenseIds).stream()
                .collect(Collectors.groupingBy(
                        adj -> adj.getExpensesId(),
                        Collectors.reducing(BigDecimal.ZERO,
                                adj -> adj.getAdjustmentAmount(),
                                BigDecimal::add)
                ));
    }

    @CacheEvict(allEntries = true)
    public Expense addExpense(ExpenseRequest request) {
        logger.info("Adding expense for userId: {}", request.getUserId());
        Expense e = new Expense();
        e.setUserId(request.getUserId());
        e.setExpenseName(request.getExpenseName());
        e.setExpenseAmount(request.getExpenseAmount());
        e.setUserExpenseCategoryId(request.getUserExpenseCategoryId());
        e.setExpenseDate(request.getExpenseDate());
        e.setLastUpdateTmstp(LocalDateTime.now());
        Expense saved = expenseRepository.save(e);
        closingBalanceService.recalculate(request.getUserId());
        if (saved.getExpenseDate() != null) {
            events.publishEvent(new ExpensesChangedEvent(saved.getUserId(), Set.of(YearMonth.from(saved.getExpenseDate()))));
        }
        return saved;
    }

    public Optional<Expense> findById(Integer id) {
        return expenseRepository.findById(id);
    }

    @CacheEvict(allEntries = true)
    public Expense updateExpense(ExpenseRequest request) {
        if (request.getExpensesId() == null) {
            throw new IllegalArgumentException("expensesId is required for update");
        }
        Optional<Expense> opt = expenseRepository.findById(request.getExpensesId());
        if (opt.isEmpty()) {
            throw new IllegalArgumentException("expense not found");
        }
        Expense e = opt.get();
        // Only the owner may update; userId is always the signed-in user here
        if (request.getUserId() == null || !request.getUserId().equals(e.getUserId())) {
            throw new IllegalArgumentException("expense not found");
        }
        Set<YearMonth> months = new HashSet<>();
        if (e.getExpenseDate() != null) months.add(YearMonth.from(e.getExpenseDate()));
        if (request.getExpenseName() != null) e.setExpenseName(request.getExpenseName());
        if (request.getExpenseAmount() != null) e.setExpenseAmount(request.getExpenseAmount());
        if (request.getUserExpenseCategoryId() != null) e.setUserExpenseCategoryId(request.getUserExpenseCategoryId());
        if (request.getExpenseDate() != null) e.setExpenseDate(request.getExpenseDate());
        e.setLastUpdateTmstp(LocalDateTime.now());
        logger.info("Updated expense {} for userId: {}", request.getExpensesId(), e.getUserId());
        Expense saved = expenseRepository.save(e);
        closingBalanceService.recalculate(e.getUserId());
        if (saved.getExpenseDate() != null) months.add(YearMonth.from(saved.getExpenseDate()));
        if (!months.isEmpty()) events.publishEvent(new ExpensesChangedEvent(saved.getUserId(), months));
        return saved;
    }

    /** Its adjustments go with it: they mean nothing without the expense, and the database refuses to orphan them. */
    @org.springframework.transaction.annotation.Transactional
    @CacheEvict(allEntries = true)
    public boolean deleteExpense(String userId, Integer expensesId) {
        if (expensesId == null || userId == null) {
            return false;
        }
        Optional<Expense> opt = expenseRepository.findById(expensesId);
        if (opt.isEmpty()) {
            return false;
        }
        Expense e = opt.get();
        if (e.getUserId() == null || !e.getUserId().equals(userId)) {
            return false;
        }
        adjustmentRepository.deleteByExpensesId(expensesId);
        expenseRepository.deleteById(expensesId);
        logger.info("Deleted expense {} for userId: {}", expensesId, userId);
        closingBalanceService.recalculate(userId);
        return true;
    }
}
