package com.expensetracker.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** "Name contains KEYWORD" puts the expense in a category. Learned rules come from the user's corrections. */
@Entity
@Table(name = "category_rules")
@Getter
@Setter
@NoArgsConstructor
public class CategoryRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "rule_id")
    private Integer ruleId;

    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    /** Stored upper-case */
    @Column(name = "keyword", nullable = false, length = 50)
    private String keyword;

    @Column(name = "user_expense_category_id", nullable = false)
    private Integer categoryId;

    @Column(name = "learned", nullable = false)
    private boolean learned;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
