package com.expensetracker.service;

import com.expensetracker.exception.BadRequestException;
import com.expensetracker.exception.UserNotFoundException;
import com.expensetracker.model.User;
import com.expensetracker.repository.IncomeRepository;
import com.expensetracker.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** What the home page shows about money: in the bank, for this month, kept for the next one, and still to come. */
@Service
public class BalanceService {

    private static final BigDecimal LIMIT = new BigDecimal("99999999.99");

    private final UserRepository users;
    private final IncomeRepository incomes;
    private final CurrentBalanceUpdateService balances;
    private final IncomeEstimatesService estimates;
    private final Clock clock;

    public BalanceService(UserRepository users, IncomeRepository incomes, CurrentBalanceUpdateService balances,
                          IncomeEstimatesService estimates, Clock clock) {
        this.users = users;
        this.incomes = incomes;
        this.balances = balances;
        this.estimates = estimates;
        this.clock = clock;
    }

    /**
     * @param entered true when it is in the income list already, dated later this month
     */
    public record Expected(String name, BigDecimal amount, LocalDate date, boolean entered) {}

    /**
     * @param bankBalance           every entry up to today
     * @param currentClosingBalance what this month has, including entries dated later this month
     * @param heldIncome            income of this month that is kept for the next one
     * @param expected              income of this month that has not come in yet
     */
    public record Balances(String userId, BigDecimal bankBalance, BigDecimal currentClosingBalance,
                           BigDecimal heldIncome, List<Expected> expected) {}

    @Transactional(readOnly = true)
    public Balances of(String userId) {
        User user = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        LocalDate today = LocalDate.now(clock);
        YearMonth month = YearMonth.from(today);
        List<Expected> expected = new ArrayList<>();
        incomes.findByUserIdAndReceivedDateBetween(userId, today.plusDays(1), month.atEndOfMonth())
                .forEach(i -> expected.add(new Expected(i.getSource(), i.getAmount(), i.getReceivedDate(), true)));
        estimates.stillExpected(userId)
                .forEach(e -> expected.add(new Expected(e.getSource(), e.getAmount(), e.getReceivedDate(), false)));
        expected.sort(Comparator.comparing(Expected::date));
        BigDecimal held = balances.heldIncome(userId, month);
        return new Balances(userId, balances.bankBalance(user, today), balances.budget(user, month), held, expected);
    }

    /** The real balance, typed by the user or read from a statement, at the end of a day (today when not given). */
    public Balances setBank(String userId, BigDecimal amount, LocalDate asOf) {
        LocalDate today = LocalDate.now(clock);
        if (amount == null) throw new BadRequestException("Enter your bank balance");
        if (amount.abs().compareTo(LIMIT) > 0) throw new BadRequestException("That amount is too large");
        if (asOf != null && asOf.isAfter(today)) throw new BadRequestException("The day cannot be in the future");
        balances.setBankBalance(userId, amount.setScale(2, java.math.RoundingMode.HALF_UP), asOf != null ? asOf : today);
        return of(userId);
    }
}
