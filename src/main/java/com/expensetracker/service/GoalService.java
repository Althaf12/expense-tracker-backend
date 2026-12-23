package com.expensetracker.service;

import com.expensetracker.dto.GoalDto.ContributionRequest;
import com.expensetracker.dto.GoalDto.ContributionView;
import com.expensetracker.dto.GoalDto.GoalRequest;
import com.expensetracker.dto.GoalDto.GoalView;
import com.expensetracker.exception.BadRequestException;
import com.expensetracker.exception.ResourceNotFoundException;
import com.expensetracker.model.GoalContribution;
import com.expensetracker.model.SavingsGoal;
import com.expensetracker.repository.GoalContributionRepository;
import com.expensetracker.repository.SavingsGoalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Savings goals and the money put towards them. Not linked to the balance. */
@Service
public class GoalService {

    static final int MAX_GOALS = 50;
    static final int MAX_CONTRIBUTIONS = 1000;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999.99");

    private final SavingsGoalRepository goals;
    private final GoalContributionRepository contributions;
    private final Clock clock;

    public GoalService(SavingsGoalRepository goals, GoalContributionRepository contributions, Clock clock) {
        this.goals = goals;
        this.contributions = contributions;
        this.clock = clock;
    }

    public List<GoalView> list(String userId) {
        List<SavingsGoal> list = goals.findByUserIdOrderByCreatedAtAscGoalIdAsc(userId);
        if (list.isEmpty()) return List.of();
        Map<Integer, List<GoalContribution>> byGoal = new HashMap<>();
        for (GoalContribution c : contributions.findByGoalIdInOrderByContributionDateDescContributionIdDesc(
                list.stream().map(SavingsGoal::getGoalId).toList())) {
            byGoal.computeIfAbsent(c.getGoalId(), k -> new ArrayList<>()).add(c);
        }
        return list.stream().map(g -> view(g, byGoal.getOrDefault(g.getGoalId(), List.of()))).toList();
    }

    @Transactional
    public GoalView create(String userId, GoalRequest req) {
        validate(req);
        if (goals.countByUserId(userId) >= MAX_GOALS) throw new BadRequestException("You can have at most " + MAX_GOALS + " goals");
        SavingsGoal g = new SavingsGoal();
        g.setUserId(userId);
        g.setCreatedAt(LocalDateTime.now(clock));
        apply(g, req);
        return view(goals.save(g), List.of());
    }

    @Transactional
    public GoalView update(String userId, Integer goalId, GoalRequest req) {
        SavingsGoal g = owned(userId, goalId);
        validate(req);
        apply(g, req);
        goals.save(g);
        return find(g);
    }

    @Transactional
    public void delete(String userId, Integer goalId) {
        goals.delete(owned(userId, goalId));
    }

    @Transactional
    public GoalView addContribution(String userId, Integer goalId, ContributionRequest req) {
        SavingsGoal g = owned(userId, goalId);
        if (req == null || req.amount() == null || req.amount().signum() == 0) {
            throw new BadRequestException("Enter an amount to add or, with a minus sign, to take out");
        }
        if (req.amount().abs().compareTo(MAX_AMOUNT) > 0) throw new BadRequestException("That amount is too large");
        String note = req.note() == null ? null : req.note().trim();
        if (note != null && note.length() > 100) throw new BadRequestException("A note can be at most 100 characters");
        if (contributions.countByGoalId(goalId) >= MAX_CONTRIBUTIONS) throw new BadRequestException("This goal has too many entries");
        BigDecimal amount = req.amount().setScale(2, RoundingMode.HALF_UP);
        if (saved(entries(goalId)).add(amount).signum() < 0) {
            throw new BadRequestException("You cannot take out more than has been saved");
        }
        GoalContribution c = new GoalContribution();
        c.setGoalId(goalId);
        c.setAmount(amount);
        c.setContributionDate(req.date() == null ? LocalDate.now(clock) : req.date());
        c.setNote(note == null || note.isEmpty() ? null : note);
        c.setCreatedAt(LocalDateTime.now(clock));
        contributions.save(c);
        return find(g);
    }

    @Transactional
    public GoalView deleteContribution(String userId, Integer goalId, Integer contributionId) {
        SavingsGoal g = owned(userId, goalId);
        GoalContribution c = contributions.findByContributionIdAndGoalId(contributionId, goalId)
                .orElseThrow(() -> new ResourceNotFoundException("Entry not found"));
        if (saved(entries(goalId)).subtract(c.getAmount()).signum() < 0) {
            throw new BadRequestException("Removing this would leave less than nothing saved");
        }
        contributions.delete(c);
        return find(g);
    }

    private SavingsGoal owned(String userId, Integer goalId) {
        return goals.findByGoalIdAndUserId(goalId, userId).orElseThrow(() -> new ResourceNotFoundException("Goal not found"));
    }

    private List<GoalContribution> entries(Integer goalId) {
        return contributions.findByGoalIdInOrderByContributionDateDescContributionIdDesc(List.of(goalId));
    }

    private GoalView find(SavingsGoal g) {
        return view(g, entries(g.getGoalId()));
    }

    private static BigDecimal saved(List<GoalContribution> list) {
        return list.stream().map(GoalContribution::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private GoalView view(SavingsGoal g, List<GoalContribution> list) {
        BigDecimal saved = saved(list);
        boolean reached = saved.compareTo(g.getTargetAmount()) >= 0;
        BigDecimal perMonth = null;
        if (!reached && g.getTargetDate() != null) {
            long months = Math.max(1, ChronoUnit.MONTHS.between(YearMonth.now(clock), YearMonth.from(g.getTargetDate())) + 1);
            perMonth = g.getTargetAmount().subtract(saved).divide(BigDecimal.valueOf(months), 2, RoundingMode.CEILING);
        }
        List<ContributionView> views = list.stream()
                .map(c -> new ContributionView(c.getContributionId(), c.getAmount(), c.getContributionDate(), c.getNote())).toList();
        return new GoalView(g.getGoalId(), g.getName(), g.getTargetAmount(), g.getTargetDate(), saved, reached, perMonth, views);
    }

    private void apply(SavingsGoal g, GoalRequest req) {
        g.setName(req.name().trim().replaceAll("\\s+", " "));
        g.setTargetAmount(req.targetAmount().setScale(2, RoundingMode.HALF_UP));
        g.setTargetDate(req.targetDate());
        g.setUpdatedAt(LocalDateTime.now(clock));
    }

    private static void validate(GoalRequest req) {
        if (req == null || req.name() == null || req.name().isBlank()) throw new BadRequestException("Give the goal a name");
        if (req.name().trim().length() > 100) throw new BadRequestException("The name can be at most 100 characters");
        if (req.targetAmount() == null || req.targetAmount().signum() <= 0) throw new BadRequestException("The target must be more than zero");
        if (req.targetAmount().compareTo(MAX_AMOUNT) > 0) throw new BadRequestException("That target is too large");
    }
}
