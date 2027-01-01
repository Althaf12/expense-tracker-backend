package com.expensetracker.service;

import com.expensetracker.dto.StatementPreview;
import com.expensetracker.model.MonthlyBalance;
import com.expensetracker.repository.ExpenseAdjustmentRepository;
import com.expensetracker.repository.IncomeEstimatesRepository;
import com.expensetracker.repository.MonthlyBalanceRepository;
import com.expensetracker.service.StatementMatcher.Entry;
import com.expensetracker.service.StatementMatcher.Kind;
import com.expensetracker.service.StatementMatcher.Line;
import com.expensetracker.service.StatementMatcher.Match;
import org.springframework.cache.annotation.CacheEvict;
import java.time.Clock;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import com.expensetracker.dto.BankStatementImportResult;
import com.expensetracker.dto.BankStatementTransactionDTO;
import com.expensetracker.exception.BankStatementProcessingException;
import com.expensetracker.exception.UserNotFoundException;
import com.expensetracker.model.Expense;
import com.expensetracker.model.Income;
import com.expensetracker.model.User;
import com.expensetracker.model.UserExpenseCategory;
import com.expensetracker.repository.ExpenseRepository;
import com.expensetracker.repository.IncomeRepository;
import com.expensetracker.repository.UserRepository;
import com.expensetracker.repository.UserExpenseCategoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Adds the transactions of an HDFC statement PDF to the expenses and incomes.
 *
 * <ol>
 *   <li>Find where the new lines start: after the last line that was uploaded before; else after the line that shows
 *       the user's bank balance; else after the line that shows the closing balance of one of the last months; else at
 *       the beginning.</li>
 *   <li>Compare those lines with what is in the app ({@link StatementMatcher}), so that nothing is added twice.</li>
 *   <li>{@link #preview} shows the result; {@link #importStatement} does the same again and applies the choices.</li>
 * </ol>
 */
@Service
public class BankStatementImportService {

    private static final Logger logger = LoggerFactory.getLogger(BankStatementImportService.class);

    /** Maximum length for expense_name / income.source columns (DB constraint). */
    private static final int MAX_NAME_LENGTH = 100;
    /** Expense names from a statement keep this many characters (before stars are removed). */
    private static final int EXPENSE_NAME_LENGTH = 25;

    private final HdfcStatementParserService parserService;
    private final UserRepository userRepository;
    private final UserExpenseCategoryRepository categoryRepository;
    private final CategoryRuleService categoryRules;
    private final ExpenseRepository expenseRepository;
    private final IncomeRepository incomeRepository;
    private final ClosingBalanceService closingBalanceService;
    private final BankStatementPasswordService passwordService;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final CurrentBalanceUpdateService balances;
    private final RecurringService recurring;
    private final IncomeEstimatesService estimates;
    private final IncomeEstimatesRepository estimatesRepository;
    private final ExpenseAdjustmentRepository adjustmentRepository;
    private final MonthlyBalanceRepository monthlyBalanceRepository;
    private final Clock clock;

    @Autowired
    public BankStatementImportService(HdfcStatementParserService parserService,
                                      UserRepository userRepository,
                                      UserExpenseCategoryRepository categoryRepository,
                                      CategoryRuleService categoryRules,
                                      ExpenseRepository expenseRepository,
                                      IncomeRepository incomeRepository,
                                      ClosingBalanceService closingBalanceService,
                                      BankStatementPasswordService passwordService,
                                      org.springframework.context.ApplicationEventPublisher events,
                                      CurrentBalanceUpdateService balances,
                                      RecurringService recurring,
                                      IncomeEstimatesService estimates,
                                      IncomeEstimatesRepository estimatesRepository,
                                      ExpenseAdjustmentRepository adjustmentRepository,
                                      MonthlyBalanceRepository monthlyBalanceRepository,
                                      Clock clock) {
        this.parserService        = parserService;
        this.userRepository       = userRepository;
        this.categoryRepository   = categoryRepository;
        this.categoryRules        = categoryRules;
        this.expenseRepository    = expenseRepository;
        this.incomeRepository     = incomeRepository;
        this.closingBalanceService = closingBalanceService;
        this.passwordService      = passwordService;
        this.events               = events;
        this.balances             = balances;
        this.recurring            = recurring;
        this.estimates            = estimates;
        this.estimatesRepository  = estimatesRepository;
        this.adjustmentRepository = adjustmentRepository;
        this.monthlyBalanceRepository = monthlyBalanceRepository;
        this.clock                = clock;
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /** Preferred category name for bank-statement imports. */
    private static final String PREFERRED_CATEGORY = "House Expenses";
    /** Fallback category name. */
    private static final String FALLBACK_CATEGORY  = "Miscellaneous";

    /**
     * Import transactions from an HDFC bank statement PDF.
     *
     * <h3>Password scenarios</h3>
     * <ol>
     *   <li>{@code useStoredPassword=true}  – decrypt the password stored in DB; fail if none exists.</li>
     *   <li>{@code password} provided + {@code storePassword=true}  – verify the PDF unlocks, then
     *       encrypt and save (replacing any existing stored password).</li>
     *   <li>{@code password} provided + {@code storePassword=false} – use for this import only; do not store.</li>
     *   <li>No password and {@code useStoredPassword=false}  – treat as an unprotected PDF.</li>
     * </ol>
     *
     * @param file              the uploaded PDF file
     * @param userId            the user performing the import
     * @param explicitPassword  plain-text password supplied by the user (may be {@code null})
     * @param useStoredPassword when {@code true} the DB-stored password is used
     * @param storePassword     when {@code true} the supplied {@code explicitPassword} is saved to DB
     * @param choices           what the user picked per line (its ref): ADD, SKIP or the key of an option. Lines
     *                          without one get the same default as in the preview; {@code null} means all defaults
     * @return summary of what was imported
     */
    @Transactional
    @CacheEvict(cacheNames = {"expenses", "incomes", "users"}, allEntries = true)
    public BankStatementImportResult importStatement(MultipartFile file,
                                                     String userId,
                                                     String explicitPassword,
                                                     boolean useStoredPassword,
                                                     boolean storePassword,
                                                     Map<String, String> choices) {
        // ── 1. Validate user ────────────────────────────────────────────────
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException(userId));

        List<String> messages = new ArrayList<>();

        // ── 2. Resolve the effective PDF password ────────────────────────────
        String effectivePassword = resolvePassword(
                userId, explicitPassword, useStoredPassword, storePassword, file, messages);

        // ── 3. Resolve expense category ──────────────────────────────────────
        Integer resolvedCategoryId = resolveExpenseCategory(userId, messages);
        if (resolvedCategoryId == null) {
            throw new BankStatementProcessingException(
                    "No active expense category found for user " + userId
                    + ". Please create at least one active expense category before importing.");
        }

        // ── 4. Read the PDF and compare it with what is in the app ───────────
        Plan plan = plan(user, parserService.parseStatement(file, effectivePassword));

        // ── 5. Apply the choices ─────────────────────────────────────────────
        int expensesAdded = 0, incomesAdded = 0, alreadyThere = 0, skippedCount = 0;
        Set<YearMonth> changedMonths = new HashSet<>();
        Set<String> taken = new HashSet<>();
        for (Match m : plan.lines()) {
            Line line = m.line();
            String choice = choices == null ? null : choices.get(line.ref());
            if (choice == null) choice = defaultChoice(m);
            if (choice.equals(SKIP)) {
                skippedCount++;
                continue;
            }
            if (choice.equals(ADD)) {
                if (line.income()) {
                    saveIncome(userId, line, line.narration());
                    incomesAdded++;
                } else {
                    saveExpense(userId, line, expenseNameFor(line.narration()), categoryFor(userId, line.narration(), resolvedCategoryId));
                    expensesAdded++;
                    changedMonths.add(YearMonth.from(line.date()));
                }
                continue;
            }
            String key = choice;
            Entry entry = m.options().stream().filter(o -> o.key().equals(key)).findFirst().orElseThrow(() ->
                    new BankStatementProcessingException("Your entries changed since you checked this statement. Please upload it again."));
            if (!taken.add(key)) {
                throw new BankStatementProcessingException("Two statement lines are set to be the same entry, \"" + entry.name()
                        + "\". Please choose one of them.");
            }
            switch (entry.kind()) {
                case EXPENSE -> {
                    Expense e = expenseRepository.findById(Integer.valueOf(entry.id())).orElseThrow();
                    if (e.getExpenseAmount().compareTo(line.amount()) != 0) {
                        e.setExpenseAmount(line.amount());
                        changedMonths.add(YearMonth.from(e.getExpenseDate()));
                    }
                    e.setBankRef(line.ref());
                    expenseRepository.save(e);
                    alreadyThere++;
                }
                case INCOME -> {
                    Income i = incomeRepository.findById(Integer.valueOf(entry.id())).orElseThrow();
                    i.setAmount(line.amount());
                    i.setBankRef(line.ref());
                    incomeRepository.save(i);
                    alreadyThere++;
                }
                case REFUND -> alreadyThere++;
                case ESTIMATE -> {
                    Income saved = saveIncome(userId, line, entry.name());
                    estimatesRepository.findByIncomeEstimatesIdAndUserId(Integer.valueOf(entry.id()), userId).ifPresent(est -> {
                        est.setReceivedIncomeId(saved.getIncomeId());
                        estimatesRepository.save(est);
                    });
                    incomesAdded++;
                }
                case RECURRING -> {
                    RecurringService.Unposted due = plan.unposted().get(entry.id());
                    Expense saved = saveExpense(userId, line, due.name(), due.categoryId());
                    if (recurring.paidBy(due.recurringId(), due.date(), saved.getExpensesId())) {
                        expensesAdded++;
                        changedMonths.add(YearMonth.from(line.date()));
                    } else {
                        // It was marked as paid a moment ago
                        expenseRepository.delete(saved);
                        alreadyThere++;
                    }
                }
            }
        }

        // ── 6. Remember where this statement ended, and refresh the balance ──
        String lastRef = plan.lastRef();
        if (user.getStatementRef() == null || dayOf(user.getStatementRef()).compareTo(dayOf(lastRef)) <= 0) {
            user.setStatementRef(lastRef);
        }
        userRepository.save(user);
        closingBalanceService.recalculate(userId);
        // Budget alerts run once this import is committed
        if (!changedMonths.isEmpty()) events.publishEvent(new ExpensesChangedEvent(userId, changedMonths));

        // ── 7. Compare with the bank, on the last day of the statement ───────
        String balanceWarning = null;
        BigDecimal tracked = balances.bankBalance(user, plan.lastDay());
        if (tracked.compareTo(plan.closing()) != 0) {
            balanceWarning = String.format(
                    "On %s your bank shows ₹%s, but the app has ₹%s.",
                    plan.lastDay(), plan.closing().toPlainString(), tracked.toPlainString());
        }

        logger.info("Import complete for userId={}: start={}, expenses={}, incomes={}, alreadyThere={}, skipped={}, balanceMatches={}",
                userId, plan.startedFrom(), expensesAdded, incomesAdded, alreadyThere, skippedCount, balanceWarning == null);

        BankStatementImportResult result = new BankStatementImportResult();
        result.setExpensesAdded(expensesAdded);
        result.setIncomesAdded(incomesAdded);
        result.setAlreadyThere(alreadyThere);
        result.setSkippedCount(skippedCount);
        result.setMessages(messages);
        result.setStatementClosingBalance(plan.closing());
        result.setStatementDate(plan.lastDay());
        result.setBankBalance(tracked);
        result.setBalanceMatchWarning(balanceWarning);
        return result;
    }

    /** What {@link #importStatement} would do. Changes nothing. */
    @Transactional(readOnly = true)
    public StatementPreview preview(MultipartFile file, String userId, String explicitPassword, boolean useStoredPassword) {
        User user = userRepository.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        List<String> messages = new ArrayList<>();
        String password = resolvePassword(userId, explicitPassword, useStoredPassword, false, file, messages);
        Plan plan = plan(user, parserService.parseStatement(file, password));
        List<StatementPreview.Line> lines = plan.lines().stream().map(m -> new StatementPreview.Line(
                m.line().ref(), m.line().date(), m.line().narration(), m.line().amount(), m.line().income(), m.status().name(),
                defaultChoice(m), m.options().stream().map(o ->
                        new StatementPreview.Option(o.key(), o.kind().name(), o.name(), o.amount(), o.date())).toList())).toList();
        return new StatementPreview(plan.startedFrom(), plan.startDate(), plan.earlier(), plan.lastDay(), plan.closing(), lines, List.of());
    }

    // -----------------------------------------------------------------------
    // Comparing with the app
    // -----------------------------------------------------------------------

    private static final String ADD = "ADD";
    private static final String SKIP = "SKIP";

    private record Plan(String startedFrom, LocalDate startDate, int earlier, List<Match> lines,
                        Map<String, RecurringService.Unposted> unposted, String lastRef, LocalDate lastDay, BigDecimal closing) {}

    private static String defaultChoice(Match m) {
        return m.entry() != null ? m.entry().key() : ADD;
    }

    /** The bank's own identity of a line: its day, reference number and the balance after it. */
    private static String refOf(BankStatementTransactionDTO t) {
        return t.getTransactionDate() + "|" + t.getReferenceNo() + "|" + t.getClosingBalance().toPlainString();
    }

    private static String dayOf(String ref) {
        return ref.substring(0, 10);
    }

    private Plan plan(User user, HdfcStatementParserService.StatementParseResult statement) {
        List<BankStatementTransactionDTO> rows = statement.getTransactions().stream()
                .filter(t -> t.getClosingBalance() != null && t.getTransactionDate() != null).toList();
        if (rows.isEmpty()) {
            throw new BankStatementProcessingException(
                    "No transactions could be parsed from the uploaded bank statement. "
                    + "Please ensure this is a valid HDFC Bank account statement.");
        }
        String userId = user.getUserId();
        LocalDate first = rows.stream().map(BankStatementTransactionDTO::getTransactionDate).min(LocalDate::compareTo).orElseThrow();
        LocalDate last = rows.stream().map(BankStatementTransactionDTO::getTransactionDate).max(LocalDate::compareTo).orElseThrow();
        LocalDate from = first.minusDays(StatementMatcher.INCOME_DAYS), to = last.plusDays(StatementMatcher.INCOME_DAYS);

        List<Entry> entries = new ArrayList<>();
        expenseRepository.findByUserIdAndExpenseDateBetween(userId, from, to).stream().filter(e -> e.getExpenseAmount() != null)
                .forEach(e -> entries.add(new Entry(Kind.EXPENSE, String.valueOf(e.getExpensesId()), e.getExpenseName(),
                        e.getExpenseAmount(), e.getExpenseDate(), e.getBankRef())));
        incomeRepository.findByUserIdAndReceivedDateBetween(userId, from, to)
                .forEach(i -> entries.add(new Entry(Kind.INCOME, String.valueOf(i.getIncomeId()), i.getSource(),
                        i.getAmount(), i.getReceivedDate(), i.getBankRef())));

        // Where the new lines start
        Set<String> known = entries.stream().map(Entry::bankRef).filter(Objects::nonNull).collect(Collectors.toSet());
        if (user.getStatementRef() != null) known.add(user.getStatementRef());
        String startedFrom = "LAST_UPLOAD";
        int start = lastIndex(rows, t -> known.contains(refOf(t)));
        if (start < 0) {
            startedFrom = "BANK_BALANCE";
            BigDecimal bank = balances.bankBalance(user, LocalDate.now(clock));
            start = lastIndex(rows, t -> t.getClosingBalance().compareTo(bank) == 0);
        }
        // Nothing uploaded before the 1st: continue from where a month closed
        for (int back = 1; start < 0 && back <= 3; back++) {
            startedFrom = "MONTH_CLOSING";
            YearMonth month = YearMonth.now(clock).minusMonths(back);
            BigDecimal closing = monthlyBalanceRepository.findByUserIdAndYearAndMonth(userId, month.getYear(), month.getMonthValue())
                    .map(MonthlyBalance::getClosingBalance).orElse(null);
            if (closing == null) continue;
            // The bank also holds the salary that is kept for the next month
            for (BigDecimal balance : List.of(closing.add(balances.heldIncome(userId, month)), closing)) {
                if (start < 0) start = lastIndex(rows, t -> !t.getTransactionDate().isAfter(month.atEndOfMonth())
                        && t.getClosingBalance().compareTo(balance) == 0);
            }
        }
        if (start < 0) startedFrom = "BEGINNING";

        List<Line> lines = new ArrayList<>();
        int earlier = 0;
        BigDecimal before = statement.getSummaryOpeningBalance();
        for (int i = 0; i < rows.size(); i++) {
            BankStatementTransactionDTO t = rows.get(i);
            BigDecimal change = before == null ? BigDecimal.ZERO : t.getClosingBalance().subtract(before);
            before = t.getClosingBalance();
            if (change.signum() == 0) continue;
            if (i <= start) earlier++;
            lines.add(new Line(refOf(t), t.getTransactionDate(), t.getValueDate() != null ? t.getValueDate() : t.getTransactionDate(),
                    t.getNarration(), change.abs(), change.signum() > 0));
        }

        adjustmentRepository.findCompletedBetween(userId, from, to).forEach(a -> entries.add(new Entry(Kind.REFUND,
                String.valueOf(a.getExpenseAdjustmentsId()), a.getAdjustmentReason(), a.getAdjustmentAmount(), a.getAdjustmentDate(), null)));
        estimates.stillExpected(userId).forEach(e -> entries.add(new Entry(Kind.ESTIMATE,
                String.valueOf(e.getIncomeEstimatesId()), e.getSource(), e.getAmount(), e.getReceivedDate(), null)));
        Map<String, RecurringService.Unposted> unposted = new HashMap<>();
        for (Line line : lines.subList(earlier, lines.size())) {
            if (line.income()) continue;
            for (RecurringService.Unposted u : recurring.unposted(userId, line.amount(), line.date(), StatementMatcher.DAYS)) {
                String id = u.recurringId() + ":" + u.date();
                if (unposted.put(id, u) == null) entries.add(new Entry(Kind.RECURRING, id, u.name(), line.amount(), u.date(), null));
            }
        }

        // The earlier lines take their own entries first, so that those are not mistaken for a new line
        List<Match> matches = StatementMatcher.match(lines, entries);
        BankStatementTransactionDTO end = rows.get(rows.size() - 1);
        return new Plan(startedFrom, start < 0 ? first : rows.get(start).getTransactionDate(), earlier,
                matches.subList(earlier, matches.size()), unposted, refOf(end), end.getTransactionDate(), end.getClosingBalance());
    }

    private static int lastIndex(List<BankStatementTransactionDTO> rows, Predicate<BankStatementTransactionDTO> test) {
        for (int i = rows.size() - 1; i >= 0; i--) if (test.test(rows.get(i))) return i;
        return -1;
    }

    // -----------------------------------------------------------------------
    // Password resolution
    // -----------------------------------------------------------------------

    /**
     * Determines the effective PDF password to use — and optionally stores it — based on
     * the combination of flags the caller provided.
     */
    private String resolvePassword(String userId,
                                   String explicitPassword,
                                   boolean useStoredPassword,
                                   boolean storePassword,
                                   MultipartFile file,
                                   List<String> messages) {

        boolean hasExplicit = explicitPassword != null && !explicitPassword.isBlank();
        boolean hasStored   = passwordService.hasStoredPassword(userId);

        // ── Scenario A: use stored password ─────────────────────────────────
        if (useStoredPassword) {
            if (!hasStored) {
                throw new BankStatementProcessingException(
                        "No stored PDF password found for your account. "
                        + "Please provide the password manually.");
            }
            String decrypted = passwordService.getDecryptedPassword(userId);
            messages.add("Using your stored bank statement password to unlock the PDF.");
            logger.info("Using stored PDF password for userId={}", userId);
            return decrypted;
        }

        // ── Scenario B/C: explicit password provided ─────────────────────────
        if (hasExplicit) {
            if (storePassword) {
                // Verify the PDF actually unlocks with this password before storing
                verifyPasswordUnlocksPdf(file, explicitPassword);
                passwordService.storePassword(userId, explicitPassword);
                if (hasStored) {
                    messages.add("Your bank statement password has been updated and saved securely.");
                } else {
                    messages.add("Your bank statement password has been saved securely for future imports.");
                }
                logger.info("PDF password verified and {} for userId={}",
                        hasStored ? "replaced" : "stored", userId);
            } else {
                messages.add("Using the provided password for this import only (not saved).");
            }
            return explicitPassword;
        }

        // ── Scenario D: no password at all ───────────────────────────────────
        if (hasStored) {
            // Inform the user they have a stored password they could use
            messages.add("Note: you have a stored bank statement password. "
                    + "Pass 'useStoredPassword: true' to use it automatically next time.");
        }
        return null; // unprotected PDF
    }

    /**
     * Attempts to open the PDF with the given password purely to validate it.
     * Throws {@link BankStatementProcessingException} if the password is wrong.
     */
    private void verifyPasswordUnlocksPdf(MultipartFile file, String password) {
        try {
            byte[] bytes = file.getBytes();
            org.apache.pdfbox.pdmodel.PDDocument doc =
                    org.apache.pdfbox.Loader.loadPDF(bytes, password);
            doc.close();
        } catch (org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
            throw new BankStatementProcessingException(
                    "The provided password is incorrect — it could not unlock the PDF. "
                    + "Password has NOT been saved.");
        } catch (Exception e) {
            throw new BankStatementProcessingException(
                    "Could not verify the PDF password: " + e.getMessage());
        }
    }

    // -----------------------------------------------------------------------
    // Private helpers
    // -----------------------------------------------------------------------

    /**
     * Resolves the expense category to use for imported expenses.
     *
     * <ol>
     *   <li>Try to find an active category named <em>House Expenses</em>.</li>
     *   <li>If not found, try <em>Miscellaneous</em>.</li>
     *   <li>If still not found, use the first active category (alphabetically).</li>
     * </ol>
     *
     * <p>A human-readable message is appended to {@code messages} describing
     * which category was chosen and a reminder that it can be changed later.
     *
     * @return the resolved category id, or {@code null} if the user has no active categories
     */
    private Integer resolveExpenseCategory(String userId, List<String> messages) {
        // 1. Try "House Expenses"
        Optional<UserExpenseCategory> preferred = categoryRepository
                .findByUserIdAndUserExpenseCategoryNameIgnoreCase(userId, PREFERRED_CATEGORY)
                .filter(c -> "A".equals(c.getStatus()));

        if (preferred.isPresent()) {
            return preferred.get().getUserExpenseCategoryId();
        }

        // 2. Try "Miscellaneous"
        Optional<UserExpenseCategory> fallback = categoryRepository
                .findByUserIdAndUserExpenseCategoryNameIgnoreCase(userId, FALLBACK_CATEGORY)
                .filter(c -> "A".equals(c.getStatus()));

        if (fallback.isPresent()) {
            String catName = fallback.get().getUserExpenseCategoryName();
            messages.add("'" + PREFERRED_CATEGORY + "' category not found. All expenses have been captured under '"
                    + catName + "'. You can change the category for individual expenses later if you want.");
            return fallback.get().getUserExpenseCategoryId();
        }

        // 3. Any active category
        List<UserExpenseCategory> activeCategories = categoryRepository
                .findByUserIdAndStatusOrderByUserExpenseCategoryName(userId, "A");

        if (!activeCategories.isEmpty()) {
            UserExpenseCategory any = activeCategories.get(0);
            messages.add("'" + PREFERRED_CATEGORY + "' category not found. All expenses have been captured under '"
                    + any.getUserExpenseCategoryName() + "'. You can change the category for individual expenses later if you want.");
            return any.getUserExpenseCategoryId();
        }

        return null;
    }

    /** The category a rule gives this narration, else the category the import would have used anyway. */
    public Integer categoryFor(String userId, String narration, Integer fallbackCategoryId) {
        return categoryRules.match(userId, narration).map(m -> m.categoryId()).orElse(fallbackCategoryId);
    }

    private Expense saveExpense(String userId, Line line, String name, Integer categoryId) {
        Expense expense = new Expense();
        expense.setUserId(userId);
        expense.setExpenseName(name);
        expense.setExpenseAmount(line.amount());
        expense.setUserExpenseCategoryId(categoryId);
        expense.setExpenseDate(line.date());
        expense.setBankRef(line.ref());
        expense.setLastUpdateTmstp(LocalDateTime.now());
        return expenseRepository.save(expense);
    }

    private Income saveIncome(String userId, Line line, String source) {
        LocalDate date = line.date();
        Income income = new Income();
        income.setUserId(userId);
        income.setSource(truncate(source, MAX_NAME_LENGTH));
        income.setAmount(line.amount());
        income.setReceivedDate(date);
        income.setMonth(date.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH).toUpperCase());
        income.setYear(date.getYear());
        income.setBankRef(line.ref());
        income.setLastUpdateTmstp(LocalDateTime.now());
        return incomeRepository.save(income);
    }

    /**
     * The expense name for a statement line: its first 25 characters, then every '*' removed (banks mask
     * account numbers with them), trimmed. Category rules still match the full narration.
     */
    static String expenseNameFor(String narration) {
        if (narration == null || narration.isBlank()) return "Bank Statement Import";
        String text = narration.strip();
        String name = text.substring(0, Math.min(text.length(), EXPENSE_NAME_LENGTH)).replace("*", "").strip();
        return name.isEmpty() ? "Bank Statement Import" : name;
    }

    /**
     * Truncates {@code text} to at most {@code maxLen} characters.
     * If the text is {@code null} or blank, returns {@code "Bank Statement Import"} as fallback.
     */
    private String truncate(String text, int maxLen) {
        if (text == null || text.isBlank()) return "Bank Statement Import";
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }
}




