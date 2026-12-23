package com.expensetracker.service;

import com.expensetracker.dto.TagSummary;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.model.ExpenseAdjustment;
import com.expensetracker.model.ExpenseTag;
import com.expensetracker.model.Tag;
import com.expensetracker.repository.ExpenseAdjustmentRepository;
import com.expensetracker.repository.ExpenseTagRepository;
import com.expensetracker.repository.TagRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class TagService {

    public static final int MAX_TAGS = 10;
    public static final int MAX_LENGTH = 30;

    private final TagRepository tags;
    private final ExpenseTagRepository links;
    private final ExpenseAdjustmentRepository adjustments;
    private final Owned owned;

    public TagService(TagRepository tags, ExpenseTagRepository links, ExpenseAdjustmentRepository adjustments, Owned owned) {
        this.tags = tags;
        this.links = links;
        this.adjustments = adjustments;
        this.owned = owned;
    }

    /**
     * Trims, collapses inner spaces and drops repeats that differ only in case (the first spelling wins).
     * Throws 400 when there are more than 10 or one is longer than 30 characters.
     */
    public static List<String> tidy(List<String> names) {
        if (names == null) return List.of();
        Map<String, String> byKey = new LinkedHashMap<>();
        for (String raw : names) {
            if (raw == null) continue;
            String name = raw.trim().replaceAll("\\s+", " ");
            if (name.isEmpty()) continue;
            if (name.length() > MAX_LENGTH) throw new BadRequestException("A tag can be at most " + MAX_LENGTH + " characters");
            byKey.putIfAbsent(name.toLowerCase(Locale.ROOT), name);
        }
        if (byKey.size() > MAX_TAGS) throw new BadRequestException("An expense can have at most " + MAX_TAGS + " tags");
        return new ArrayList<>(byKey.values());
    }

    /** Replaces the expense's tags. An existing tag is reused whatever its case. */
    @Transactional
    @CacheEvict(cacheNames = "expenses", allEntries = true)
    public void setTags(String userId, Integer expenseId, List<String> names) {
        List<String> wanted = tidy(names);
        owned.expense(userId, expenseId);
        links.deleteByExpenseId(expenseId);
        for (String name : wanted) {
            Tag tag = tags.findByUserIdAndNameIgnoreCase(userId, name).orElseGet(() -> tags.save(new Tag(userId, name)));
            links.save(new ExpenseTag(expenseId, tag.getTagId()));
        }
    }

    /** Tag names per expense, alphabetical; expenses without tags are absent. */
    public Map<Integer, List<String>> tagsFor(Collection<Integer> expenseIds) {
        if (expenseIds == null || expenseIds.isEmpty()) return Map.of();
        Map<Integer, List<String>> out = new HashMap<>();
        for (Object[] row : links.namesFor(expenseIds)) {
            out.computeIfAbsent((Integer) row[0], k -> new ArrayList<>()).add((String) row[1]);
        }
        return out;
    }

    /** Every tag in use, biggest total first. */
    public List<TagSummary> summaries(String userId) {
        List<Object[]> rows = tags.taggedExpenses(userId);
        if (rows.isEmpty()) return List.of();
        Set<Integer> ids = new HashSet<>();
        for (Object[] row : rows) ids.add((Integer) row[1]);
        Map<Integer, BigDecimal> adjusted = new HashMap<>();
        for (ExpenseAdjustment a : adjustments.findCompletedAdjustmentsForExpenses(new ArrayList<>(ids))) {
            adjusted.merge(a.getExpensesId(), a.getAdjustmentAmount(), BigDecimal::add);
        }

        Map<String, TagSummary> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Object[] row : rows) {
            String name = (String) row[0];
            BigDecimal amount = row[2] == null ? BigDecimal.ZERO : (BigDecimal) row[2];
            BigDecimal net = amount.subtract(adjusted.getOrDefault((Integer) row[1], BigDecimal.ZERO)).max(BigDecimal.ZERO);
            LocalDate date = (LocalDate) row[3];
            byName.merge(name, new TagSummary(name, 1, net, date, date), (a, b) -> new TagSummary(a.name(),
                    a.count() + 1, a.total().add(b.total()), earlier(a.firstDate(), b.firstDate()), later(a.lastDate(), b.lastDate())));
        }
        List<TagSummary> out = new ArrayList<>(byName.values());
        out.sort(Comparator.comparing(TagSummary::total).reversed());
        return out;
    }

    private static LocalDate earlier(LocalDate a, LocalDate b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isBefore(b) ? a : b;
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }
}
