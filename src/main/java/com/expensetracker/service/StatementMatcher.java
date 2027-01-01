package com.expensetracker.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;

/**
 * Finds the statement lines that the app has already. Each entry answers one line only, and the surest pairs are made
 * first, so that two equal payments on one day stay two.
 */
final class StatementMatcher {

    /** How far apart the bank and a hand-typed entry may date the same payment. */
    static final int DAYS = 3;
    /** Salaries are often entered for the planned day; the user can still pick one this far away. */
    static final int INCOME_DAYS = 7;

    /** What names from a statement start with. They carry the bank's own date, so they match on that date only. */
    private static final Pattern FROM_BANK = Pattern.compile("(?i)^(UPI|POS|NEFT|RTGS|IMPS|ACH|IB|ATW|NWD|EAW|TPT|FT|CHQ)\\b.*");

    /** Words that say nothing about who paid */
    private static final Set<String> GENERAL = Set.of("SALARY", "INCOME", "BANK", "HDFC", "INTEREST", "CREDIT", "PAYTM", "RENT", "NEFT", "IMPS", "RTGS");

    private StatementMatcher() {}

    enum Kind { EXPENSE, INCOME, REFUND, ESTIMATE, RECURRING }

    enum Status { NEW, EXISTING, CHECK }

    record Line(String ref, LocalDate date, LocalDate valueDate, String narration, BigDecimal amount, boolean income) {
        long daysFrom(LocalDate day) {
            return Math.min(Math.abs(ChronoUnit.DAYS.between(date, day)), Math.abs(ChronoUnit.DAYS.between(valueDate, day)));
        }
    }

    /** Something in the app a line can be the same as. {@code id} is unique within its kind. */
    record Entry(Kind kind, String id, String name, BigDecimal amount, LocalDate date, String bankRef) {
        String key() { return kind + ":" + id; }
        boolean fromBank() { return name != null && FROM_BANK.matcher(name.trim()).matches(); }
    }

    record Match(Line line, Status status, Entry entry, List<Entry> options) {}

    static List<Match> match(List<Line> lines, List<Entry> entries) {
        Entry[] found = new Entry[lines.size()];
        Status[] status = new Status[lines.size()];
        Set<Entry> used = new HashSet<>();

        pair(lines, entries, found, status, used, Status.EXISTING, (l, e) -> l.ref().equals(e.bankRef()));
        BiPredicate<Line, Entry> same = (l, e) -> e.bankRef() == null && l.amount().compareTo(e.amount()) == 0 && fits(l, e);
        pair(lines, entries, found, status, used, Status.EXISTING, same.and((l, e) -> saved(e) && l.daysFrom(e.date()) == 0
                && Objects.equals(BankStatementImportService.expenseNameFor(l.narration()), BankStatementImportService.expenseNameFor(e.name()))));
        for (int days = 0; days <= DAYS; days++) {
            int apart = days;
            pair(lines, entries, found, status, used, Status.EXISTING,
                    same.and((l, e) -> saved(e) && l.daysFrom(e.date()) == apart && (apart == 0 || !e.fromBank())));
        }
        // Not in the app yet, but the app is waiting for it
        for (int days = 0; days <= INCOME_DAYS; days++) {
            int apart = days;
            pair(lines, entries, found, status, used, Status.CHECK, (l, e) -> e.bankRef() == null && fits(l, e) && !e.fromBank()
                    && l.daysFrom(e.date()) == apart && apart <= (e.kind() == Kind.ESTIMATE ? INCOME_DAYS : DAYS) && nearly(l, e));
        }

        // Another amount, but the bank names the same person or company
        pair(lines, entries, found, status, used, Status.CHECK, (l, e) -> l.income() && e.bankRef() == null && fits(l, e) && !e.fromBank()
                && e.kind() != Kind.REFUND && l.daysFrom(e.date()) <= INCOME_DAYS && named(l, e));

        List<Match> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            List<Entry> options = new ArrayList<>();
            if (found[i] != null) options.add(found[i]);
            if (line.income()) {
                entries.stream().filter(e -> !used.contains(e) && e.bankRef() == null && !e.fromBank() && fits(line, e))
                        .filter(e -> e.kind() != Kind.REFUND && line.daysFrom(e.date()) <= INCOME_DAYS)
                        .sorted(Comparator.comparing(e -> line.amount().subtract(e.amount()).abs())).limit(6).forEach(options::add);
            }
            out.add(new Match(line, status[i] == null ? Status.NEW : status[i], found[i], options));
        }
        return out;
    }

    private static void pair(List<Line> lines, List<Entry> entries, Entry[] found, Status[] status, Set<Entry> used,
                             Status as, BiPredicate<Line, Entry> test) {
        for (int i = 0; i < lines.size(); i++) {
            if (found[i] != null) continue;
            for (Entry e : entries) {
                if (used.contains(e) || !test.test(lines.get(i), e)) continue;
                found[i] = e;
                status[i] = as;
                used.add(e);
                break;
            }
        }
    }

    private static boolean fits(Line l, Entry e) {
        return l.income() == (e.kind() != Kind.EXPENSE && e.kind() != Kind.RECURRING);
    }

    private static boolean saved(Entry e) {
        return e.kind() != Kind.ESTIMATE && e.kind() != Kind.RECURRING;
    }

    private static boolean named(Line l, Entry e) {
        if (e.name() == null || l.narration() == null) return false;
        List<String> bank = List.of(l.narration().toUpperCase(Locale.ENGLISH).split("[^A-Z]+"));
        return Arrays.stream(e.name().toUpperCase(Locale.ENGLISH).split("[^A-Z]+"))
                .anyMatch(w -> w.length() >= 4 && !GENERAL.contains(w) && bank.contains(w));
    }

    private static boolean nearly(Line l, Entry e) {
        BigDecimal apart = l.amount().subtract(e.amount()).abs();
        return switch (e.kind()) {
            case RECURRING, REFUND -> apart.signum() == 0;
            case INCOME, ESTIMATE -> IncomeEstimatesService.nearlySame(e.amount(), l.amount());
            // A rupee, or half a percent of a larger one: typed in whole rupees, or from memory
            case EXPENSE -> apart.compareTo(BigDecimal.ONE) < 0
                    || apart.multiply(BigDecimal.valueOf(200)).compareTo(e.amount()) <= 0;
        };
    }
}
