package com.expensetracker.dto;

public final class RuleDto {

    private RuleDto() {}

    public record RuleRequest(String keyword, Integer categoryId) {}

    public record RuleView(Integer id, String keyword, Integer categoryId, String categoryName, boolean learned) {}

    /** A rule learned from a category change. previousCategoryId: what it pointed at before, null if it is new (for Undo). */
    public record LearnedRule(Integer id, String keyword, Integer categoryId, String categoryName, boolean learned,
                              Integer previousCategoryId) {}

    public record Match(Integer categoryId, String keyword) {}
}
