package com.expensetracker.service;

import com.expensetracker.dto.RuleDto.LearnedRule;
import com.expensetracker.dto.RuleDto.Match;
import com.expensetracker.dto.RuleDto.RuleView;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.exception.ResourceNotFoundException;
import com.expensetracker.model.CategoryRule;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.repository.CategoryRuleRepository;
import com.expensetracker.repository.UserExpenseCategoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * "Name contains KEYWORD" → category. Rules pick categories for imported and new expenses only; they never
 * recategorise expenses that already exist.
 */
@Service
public class CategoryRuleService {

    public static final int MAX_RULES = 200;
    static final int MAX_KEYWORD = 50;

    private final CategoryRuleRepository rules;
    private final UserExpenseCategoryRepository categories;
    private final Owned owned;

    public CategoryRuleService(CategoryRuleRepository rules, UserExpenseCategoryRepository categories, Owned owned) {
        this.rules = rules;
        this.categories = categories;
        this.owned = owned;
    }

    @Transactional(readOnly = true)
    public List<RuleView> list(String userId) {
        Map<Integer, String> names = categoryNames(userId);
        return rules.findByUserIdOrderByKeyword(userId).stream().map(r -> view(r, names)).toList();
    }

    @Transactional
    public RuleView create(String userId, String keyword, Integer categoryId) {
        UserExpenseCategory category = owned.category(userId, categoryId);
        String key = tidy(keyword);
        if (rules.findByUserIdAndKeyword(userId, key).isPresent()) {
            throw new BadRequestException("A rule for " + key + " already exists");
        }
        if (rules.countByUserId(userId) >= MAX_RULES) {
            throw new BadRequestException("You can have up to " + MAX_RULES + " rules");
        }
        CategoryRule rule = new CategoryRule();
        rule.setUserId(userId);
        rule.setKeyword(key);
        rule.setCategoryId(category.getUserExpenseCategoryId());
        return view(rules.save(rule), Map.of(category.getUserExpenseCategoryId(), category.getUserExpenseCategoryName()));
    }

    @Transactional
    public RuleView update(String userId, Integer ruleId, String keyword, Integer categoryId) {
        CategoryRule rule = rules.findByRuleIdAndUserId(ruleId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Rule not found"));
        UserExpenseCategory category = owned.category(userId, categoryId);
        String key = tidy(keyword);
        rules.findByUserIdAndKeyword(userId, key)
                .filter(other -> !other.getRuleId().equals(ruleId))
                .ifPresent(other -> { throw new BadRequestException("A rule for " + key + " already exists"); });
        rule.setKeyword(key);
        rule.setCategoryId(category.getUserExpenseCategoryId());
        return view(rules.save(rule), Map.of(category.getUserExpenseCategoryId(), category.getUserExpenseCategoryName()));
    }

    @Transactional
    public void delete(String userId, Integer ruleId) {
        rules.delete(rules.findByRuleIdAndUserId(ruleId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Rule not found")));
    }

    /** The category for an expense name: the longest matching keyword wins; inactive categories are skipped. */
    @Transactional(readOnly = true)
    public Optional<Match> match(String userId, String name) {
        if (name == null || name.isBlank()) return Optional.empty();
        String upper = name.toUpperCase(Locale.ROOT);
        Map<Integer, UserExpenseCategory> active = categories.findByUserIdAndStatusOrderByUserExpenseCategoryName(userId, "A")
                .stream().collect(Collectors.toMap(UserExpenseCategory::getUserExpenseCategoryId, Function.identity()));
        return rules.findByUserIdOrderByKeyword(userId).stream()
                .filter(r -> active.containsKey(r.getCategoryId()) && upper.contains(r.getKeyword()))
                .max(Comparator.comparingInt(r -> r.getKeyword().length()))
                .map(r -> new Match(r.getCategoryId(), r.getKeyword()));
    }

    /**
     * After the user moves an expense to another category: remember that its merchant belongs there.
     * Empty when the name has no merchant word or a rule already says exactly this.
     */
    @Transactional
    public Optional<LearnedRule> learn(String userId, String expenseName, Integer categoryId) {
        Optional<String> key = MerchantKeys.of(expenseName);
        if (key.isEmpty() || categoryId == null) return Optional.empty();
        UserExpenseCategory category = owned.category(userId, categoryId);
        Optional<CategoryRule> existing = rules.findByUserIdAndKeyword(userId, key.get());
        Integer previous = null;
        CategoryRule rule;
        if (existing.isPresent()) {
            rule = existing.get();
            if (rule.getCategoryId().equals(categoryId)) return Optional.empty();
            previous = rule.getCategoryId();
        } else {
            if (rules.countByUserId(userId) >= MAX_RULES) return Optional.empty();
            rule = new CategoryRule();
            rule.setUserId(userId);
            rule.setKeyword(key.get());
            rule.setLearned(true);
        }
        rule.setCategoryId(categoryId);
        CategoryRule saved = rules.save(rule);
        return Optional.of(new LearnedRule(saved.getRuleId(), saved.getKeyword(), categoryId,
                category.getUserExpenseCategoryName(), saved.isLearned(), previous));
    }

    private static String tidy(String keyword) {
        String key = keyword == null ? "" : keyword.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        if (key.length() < 2) throw new BadRequestException("Keyword needs at least 2 characters");
        if (key.length() > MAX_KEYWORD) throw new BadRequestException("Keyword can be up to " + MAX_KEYWORD + " characters");
        return key;
    }

    private Map<Integer, String> categoryNames(String userId) {
        return categories.findByUserIdOrderByUserExpenseCategoryName(userId).stream()
                .collect(Collectors.toMap(UserExpenseCategory::getUserExpenseCategoryId,
                        UserExpenseCategory::getUserExpenseCategoryName));
    }

    private static RuleView view(CategoryRule r, Map<Integer, String> names) {
        return new RuleView(r.getRuleId(), r.getKeyword(), r.getCategoryId(), names.get(r.getCategoryId()), r.isLearned());
    }
}
