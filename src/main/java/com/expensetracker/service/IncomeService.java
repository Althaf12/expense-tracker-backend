package com.expensetracker.service;

import com.expensetracker.dto.IncomePageRequest;
import com.expensetracker.model.Income;
import com.expensetracker.repository.IncomeRepository;
import com.expensetracker.specification.IncomeSpecification;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import com.expensetracker.util.Constants;

@CacheConfig(cacheNames = "incomes")
@Service
public class IncomeService {

    private static final Logger logger = LoggerFactory.getLogger(IncomeService.class);

    private final IncomeRepository incomeRepository;
    private final ClosingBalanceService closingBalanceService;
    private final EntityManager entityManager;
    // use centralized constants for allowed page sizes

    @Autowired
    public IncomeService(IncomeRepository incomeRepository,
                         ClosingBalanceService closingBalanceService,
                         EntityManager entityManager) {
        this.incomeRepository = incomeRepository;
        this.closingBalanceService = closingBalanceService;
        this.entityManager = entityManager;
    }

    @CacheEvict(allEntries = true)
    public Income addIncome(Income income) {
        logger.info("Adding income for userId: {}", income.getUserId());
        Income saved = incomeRepository.save(income);
        closingBalanceService.recalculate(income.getUserId());
        return saved;
    }

    @CacheEvict(allEntries = true)
    public Income updateIncome(Integer incomeId, String userId, Income updated) {
        Optional<Income> opt = incomeRepository.findById(incomeId);
        if (opt.isEmpty()) {
            throw new IllegalArgumentException("income not found");
        }
        Income existing = opt.get();
        // Only the owner may update
        if (userId == null || !userId.equals(existing.getUserId())) {
            throw new IllegalArgumentException("income not found");
        }
        if (updated.getSource() != null) existing.setSource(updated.getSource());
        if (updated.getAmount() != null) existing.setAmount(updated.getAmount());
        if (updated.getReceivedDate() != null) existing.setReceivedDate(updated.getReceivedDate());
        logger.info("Updated income {} for userId: {}", incomeId, userId);
        Income saved = incomeRepository.save(existing);
        closingBalanceService.recalculate(existing.getUserId());
        return saved;
    }

    @Cacheable(key = "#userId + ':' + #start + ':' + #end")
    public List<Income> getByUserAndDateRange(String userId, LocalDate start, LocalDate end) {
        return incomeRepository.findByUserIdAndReceivedDateBetween(userId, start, end);
    }

    @Cacheable(key = "#userId + ':' + #start + ':' + #end + ':' + #page + ':' + #size")
    public Page<Income> getByUserAndDateRange(String userId, LocalDate start, LocalDate end, int page, int size) {
        if (!Constants.ALLOWED_PAGE_SIZES.contains(size)) throw new IllegalArgumentException("invalid page size");
        PageRequest pr = PageRequest.of(Math.max(0, page), size);
        Page<Income> p = incomeRepository.findByUserIdAndReceivedDateBetween(userId, start, end, pr);
        return new PageImpl<>(p.getContent(), pr, p.getTotalElements());
    }

    // ── Filtered + sorted paged query (bypasses cache — too many key combinations) ──

    /**
     * Returns a page of {@link Income} objects applying optional server-side
     * filtering and sorting from the given {@link IncomePageRequest}.
     *
     * <p>Pass {@code null}/{@code null} for {@code dateStart}/{@code dateEnd}
     * to query across all dates.
     *
     * <p>This method is intentionally NOT cached because the combination of
     * filter/sort keys is unbounded.
     */
    public Page<Income> getFilteredIncomes(
            String userId,
            LocalDate dateStart,
            LocalDate dateEnd,
            IncomePageRequest req) {

        int page = req.getPage() != null ? Math.max(0, req.getPage()) : 0;
        int size = req.getSize() != null ? req.getSize() : 10;

        Sort sort = buildIncomeSort(req.getSortBy(), req.getSortDir());
        PageRequest pr = PageRequest.of(page, size, sort);

        Page<Income> p = incomeRepository.findAll(filterSpec(userId, dateStart, dateEnd, req), pr);
        return new PageImpl<>(p.getContent(), pr, p.getTotalElements());
    }

    /** Total of every income the same filters match, across all pages. The database adds it up. */
    public BigDecimal getFilteredTotal(String userId, LocalDate dateStart, LocalDate dateEnd, IncomePageRequest req) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<BigDecimal> q = cb.createQuery(BigDecimal.class);
        Root<Income> root = q.from(Income.class);
        q.select(cb.sum(root.<BigDecimal>get("amount")));
        q.where(filterSpec(userId, dateStart, dateEnd, req).toPredicate(root, q, cb));
        BigDecimal total = entityManager.createQuery(q).getSingleResult();
        return total != null ? total : BigDecimal.ZERO;
    }

    private Specification<Income> filterSpec(String userId, LocalDate dateStart, LocalDate dateEnd, IncomePageRequest req) {
        return IncomeSpecification.build(
                userId, dateStart, dateEnd,
                req.getFilterSource(),
                req.getFilterAmountOp(), req.getFilterAmountValue(),
                req.getFilterDateType(), req.getFilterDateValue());
    }

    /**
     * Builds a {@link Sort} for income queries.
     *
     * <p>Accepted {@code sortBy} values (case-insensitive):
     * {@code source}, {@code amount}, {@code receivedDate}.
     * Falls back to newest-receivedDate-first when {@code sortBy} is null/unrecognised.
     */
    private Sort buildIncomeSort(String sortBy, String sortDir) {
        Sort.Direction dir = "ASC".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        if (sortBy == null || sortBy.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "receivedDate")
                       .and(Sort.by(Sort.Direction.DESC, "incomeId"));
        }
        String prop = switch (sortBy.toLowerCase()) {
            case "source"                   -> "source";
            case "amount"                   -> "amount";
            case "receiveddate", "date"     -> "receivedDate";
            default                         -> "receivedDate";
        };
        return Sort.by(dir, prop).and(Sort.by(Sort.Direction.DESC, "incomeId"));
    }

    @CacheEvict(allEntries = true)
    public boolean deleteIncome(String userId, Integer incomeId) {
        if (userId == null || incomeId == null) return false;
        Optional<Income> opt = incomeRepository.findById(incomeId);
        if (opt.isEmpty()) return false;
        Income inc = opt.get();
        if (inc.getUserId() == null || !inc.getUserId().equals(userId)) return false;
        incomeRepository.deleteById(incomeId);
        logger.info("Deleted income {} for userId: {}", incomeId, userId);
        closingBalanceService.recalculate(userId);
        return true;
    }
}
