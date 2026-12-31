package com.expensetracker.service;

import com.expensetracker.dto.UserExpensesEstimatesRequest;
import com.expensetracker.dto.UserExpensesEstimatesResponse;
import com.expensetracker.exception.UserExpensesEstimatesNotFoundException;
import com.expensetracker.model.UserCreditCardEstimates;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.model.UserExpenses;
import com.expensetracker.model.UserExpensesEstimates;
import com.expensetracker.repository.UserCreditCardEstimatesRepository;
import com.expensetracker.repository.UserExpenseCategoryRepository;
import com.expensetracker.repository.UserExpensesEstimatesRepository;
import com.expensetracker.repository.UserExpensesRepository;
import com.expensetracker.util.Constants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Service
public class UserExpensesEstimatesService {

    private static final Logger logger = LoggerFactory.getLogger(UserExpensesEstimatesService.class);

    private final UserExpensesEstimatesRepository estimatesRepository;
    private final UserExpenseCategoryRepository userExpenseCategoryRepository;
    private final UserExpensesRepository userExpensesRepository;
    private final UserCreditCardEstimatesRepository creditCardEstimatesRepository;
    private final UserCreditCardEstimatesService creditCardEstimatesService;

    @Autowired
    public UserExpensesEstimatesService(UserExpensesEstimatesRepository estimatesRepository,
                                        UserExpenseCategoryRepository userExpenseCategoryRepository,
                                        UserExpensesRepository userExpensesRepository,
                                        UserCreditCardEstimatesRepository creditCardEstimatesRepository,
                                        UserCreditCardEstimatesService creditCardEstimatesService) {
        this.estimatesRepository = estimatesRepository;
        this.userExpenseCategoryRepository = userExpenseCategoryRepository;
        this.userExpensesRepository = userExpensesRepository;
        this.creditCardEstimatesRepository = creditCardEstimatesRepository;
        this.creditCardEstimatesService = creditCardEstimatesService;
    }

    // ─── CRUD ────────────────────────────────────────────────────────────────

    public List<UserExpensesEstimatesResponse> findAll(String userId) {
        return estimatesRepository.findByUserIdOrderByUserExpenseName(userId)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    public List<UserExpensesEstimatesResponse> findActive(String userId) {
        return estimatesRepository.findByUserIdAndStatusOrderByUserExpenseName(userId, "A")
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional
    public UserExpensesEstimatesResponse add(String userId, UserExpensesEstimatesRequest request) {
        if (request.getUserExpenseName() == null || request.getUserExpenseName().isBlank()) {
            throw new IllegalArgumentException("userExpenseName is required");
        }
        if (request.getUserExpenseCategoryId() == null) {
            throw new IllegalArgumentException("userExpenseCategoryId is required");
        }

        UserExpensesEstimates estimate = new UserExpensesEstimates();
        estimate.setUserId(userId);
        estimate.setUserExpenseName(request.getUserExpenseName().trim());
        estimate.setUserExpenseCategoryId(request.getUserExpenseCategoryId());
        estimate.setAmount(request.getAmount());
        estimate.setStatus(request.getStatus() != null && !request.getStatus().isBlank() ? request.getStatus() : "A");
        estimate.setLastUpdateTmstp(LocalDateTime.now());

        UserExpensesEstimates saved = estimatesRepository.save(estimate);
        logger.info("Added expense estimate id={} for userId={}", saved.getUserExpensesEstimatesId(), userId);
        return toResponse(saved);
    }

    @Transactional
    public UserExpensesEstimatesResponse update(String userId, Integer id, UserExpensesEstimatesRequest request) {
        UserExpensesEstimates estimate = estimatesRepository.findByUserExpensesEstimatesIdAndUserId(id, userId)
                .orElseThrow(() -> new UserExpensesEstimatesNotFoundException(id));

        if (request.getUserExpenseName() != null && !request.getUserExpenseName().isBlank()) {
            estimate.setUserExpenseName(request.getUserExpenseName().trim());
        }
        if (request.getUserExpenseCategoryId() != null) {
            estimate.setUserExpenseCategoryId(request.getUserExpenseCategoryId());
        }
        if (request.getAmount() != null) {
            estimate.setAmount(request.getAmount());
        }
        if (request.getStatus() != null && !request.getStatus().isBlank()) {
            estimate.setStatus(request.getStatus());
        }
        estimate.setLastUpdateTmstp(LocalDateTime.now());

        UserExpensesEstimates saved = estimatesRepository.save(estimate);
        logger.info("Updated expense estimate id={} for userId={}", id, userId);
        return toResponse(saved);
    }

    @Transactional
    public void delete(String userId, Integer id) {
        UserExpensesEstimates estimate = estimatesRepository.findByUserExpensesEstimatesIdAndUserId(id, userId)
                .orElseThrow(() -> new UserExpensesEstimatesNotFoundException(id));
        estimatesRepository.delete(estimate);
        logger.info("Deleted expense estimate id={} for userId={}", id, userId);
    }

    // ─── Sync: Estimates → UserExpenses ──────────────────────────────────────

    /**
     * Runs at the start of each month: copies every user's estimates into their planned expenses,
     * then sets the copied credit card estimates aside for viewing until the next month. Expense estimates stay.
     */
    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "userExpenses", allEntries = true),
            @CacheEvict(cacheNames = "expenses", allEntries = true)
    })
    public void syncAllUsersEstimatesToUserExpenses() {
        Set<String> userIds = new LinkedHashSet<>(estimatesRepository.findDistinctUserIds());
        userIds.addAll(creditCardEstimatesRepository.findDistinctUserIds());
        // Also those with the category but no card estimates left, so that last month's cards go away
        userIds.addAll(userExpenseCategoryRepository
                .findDistinctUserIdsByCategoryNameIgnoreCase(Constants.CREDIT_CARD_CATEGORY_NAME));
        logger.info("Starting monthly estimates sync for {} users", userIds.size());
        userIds.forEach(this::syncUser);
        logger.info("Monthly estimates sync complete");
    }

    /** The same for a single user. */
    @Transactional
    @Caching(evict = {
            @CacheEvict(cacheNames = "userExpenses", allEntries = true),
            @CacheEvict(cacheNames = "expenses", allEntries = true)
    })
    public void syncEstimatesForUser(String userId) {
        syncUser(userId);
    }

    /**
     * Planned expenses end up as the estimates page shows them: names are told apart by capitals too
     * ("Hdfc" and "HDFC" are two cards), and rows with exactly the same name and category are added up.
     * Categories without any estimate are left alone, except Credit Card, which always follows the estimates.
     */
    private void syncUser(String userId) {
        List<UserExpensesEstimates> estimates = estimatesRepository.findByUserIdOrderByUserExpenseName(userId);
        List<UserCreditCardEstimates> cards = creditCardEstimatesRepository.findByUserIdAndCopiedOnIsNullOrderByCardName(userId);
        Optional<Integer> cardCategory = userExpenseCategoryRepository
                .findByUserIdAndUserExpenseCategoryNameIgnoreCase(userId, Constants.CREDIT_CARD_CATEGORY_NAME)
                .map(UserExpenseCategory::getUserExpenseCategoryId);

        // Category → name → amount
        Map<Integer, Map<String, BigDecimal>> wanted = new LinkedHashMap<>();
        Map<Integer, Set<String>> switchedOff = new HashMap<>();
        for (UserExpensesEstimates e : estimates) {
            Integer category = e.getUserExpenseCategoryId();
            if (category == null) continue;
            Map<String, BigDecimal> amounts = wanted.computeIfAbsent(category, c -> new LinkedHashMap<>());
            if (e.getUserExpenseName() == null) continue;
            if ("A".equals(e.getStatus())) {
                addUp(amounts, e.getUserExpenseName(), e.getAmount());
            } else {
                switchedOff.computeIfAbsent(category, c -> new HashSet<>()).add(e.getUserExpenseName().trim().toLowerCase());
            }
        }
        cardCategory.ifPresent(category -> {
            Map<String, BigDecimal> amounts = wanted.computeIfAbsent(category, c -> new LinkedHashMap<>());
            for (UserCreditCardEstimates card : cards) {
                if (card.getCardName() == null || card.getCardName().isBlank()) continue;
                addUp(amounts, card.getCardName(), card.getAmount() != null ? card.getAmount() : BigDecimal.ZERO);
            }
        });

        int[] counts = new int[3];
        wanted.forEach((category, amounts) ->
                syncCategory(userId, category, amounts, switchedOff.getOrDefault(category, Set.of()), counts));
        logger.info("Estimates sync for userId={}: inserted={}, updated={}, deleted={}",
                userId, counts[0], counts[1], counts[2]);

        creditCardEstimatesService.deleteCopiedInEarlierMonths(userId);
        if (!cards.isEmpty()) {
            if (cardCategory.isPresent()) {
                creditCardEstimatesService.markCopied(userId);
            } else {
                logger.warn("No '{}' category for userId={}: {} credit card estimates kept, not copied",
                        Constants.CREDIT_CARD_CATEGORY_NAME, userId, cards.size());
            }
        }
    }

    private static void addUp(Map<String, BigDecimal> amounts, String name, BigDecimal amount) {
        BigDecimal sum = amounts.get(name.trim());
        amounts.put(name.trim(), sum == null ? amount : amount == null ? sum : sum.add(amount));
    }

    /** Makes one category's planned expenses match {@code amounts}. Adds to counts: inserted, updated, deleted. */
    private void syncCategory(String userId, Integer category, Map<String, BigDecimal> amounts,
                              Set<String> switchedOff, int[] counts) {
        // Compared here and not in the query, because the database ignores capitals
        List<UserExpenses> plans = new ArrayList<>(userExpensesRepository
                .findByUserIdAndUserExpenseCategoryIdOrderByUserExpensesId(userId, category));
        plans.removeIf(p -> p.getUserExpenseName() == null);

        Map<String, UserExpenses> matched = new HashMap<>();
        for (String name : amounts.keySet()) take(plans, p -> p.getUserExpenseName().trim().equals(name)).ifPresent(p -> matched.put(name, p));
        // The same expense typed with other capitals than last month
        for (String name : amounts.keySet()) {
            if (matched.containsKey(name)) continue;
            take(plans, p -> p.getUserExpenseName().trim().equalsIgnoreCase(name)).ifPresent(p -> matched.put(name, p));
        }

        amounts.forEach((name, amount) -> {
            UserExpenses plan = matched.get(name);
            if (plan == null) {
                plan = new UserExpenses();
                plan.setUserId(userId);
                plan.setUserExpenseCategoryId(category);
                counts[0]++;
            } else if (name.equals(plan.getUserExpenseName()) && "A".equals(plan.getStatus()) && sameAmount(plan.getAmount(), amount)) {
                return;
            } else {
                counts[1]++;
            }
            plan.setUserExpenseName(name);
            plan.setAmount(amount);
            plan.setStatus("A");
            // A new month's bill is not paid yet, even when last month's was
            plan.setPaid("N");
            plan.setLastUpdateTmstp(LocalDateTime.now());
            userExpensesRepository.save(plan);
        });

        // What is left has no estimate any more
        for (UserExpenses plan : plans) {
            if ("A".equals(plan.getStatus()) || switchedOff.contains(plan.getUserExpenseName().trim().toLowerCase())) {
                userExpensesRepository.delete(plan);
                counts[2]++;
            }
        }
    }

    private static Optional<UserExpenses> take(List<UserExpenses> plans, Predicate<UserExpenses> test) {
        Optional<UserExpenses> found = plans.stream().filter(test).findFirst();
        found.ifPresent(plans::remove);
        return found;
    }

    private static boolean sameAmount(BigDecimal a, BigDecimal b) {
        return a == null || b == null ? a == b : a.compareTo(b) == 0;
    }

    private UserExpensesEstimatesResponse toResponse(UserExpensesEstimates e) {
        UserExpensesEstimatesResponse r = new UserExpensesEstimatesResponse();
        r.setUserExpensesEstimatesId(e.getUserExpensesEstimatesId());
        r.setUserId(e.getUserId());
        r.setUserExpenseName(e.getUserExpenseName());
        r.setUserExpenseCategoryId(e.getUserExpenseCategoryId());

        String catName = null;
        if (e.getUserExpenseCategoryId() != null) {
            Optional<UserExpenseCategory> catOpt = userExpenseCategoryRepository.findById(e.getUserExpenseCategoryId());
            if (catOpt.isPresent()) catName = catOpt.get().getUserExpenseCategoryName();
        }
        r.setUserExpenseCategoryName(catName);
        r.setAmount(e.getAmount());
        r.setLastUpdateTmstp(e.getLastUpdateTmstp());
        r.setStatus(e.getStatus());
        return r;
    }
}
