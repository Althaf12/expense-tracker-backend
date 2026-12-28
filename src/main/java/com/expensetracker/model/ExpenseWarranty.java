package com.expensetracker.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A product bought with an expense and the last day of its warranty. */
@Entity
@Table(name = "expense_warranties")
@Getter
@Setter
@NoArgsConstructor
public class ExpenseWarranty {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "warranty_id")
    private Integer warrantyId;

    @Column(name = "expenses_id", nullable = false)
    private Integer expensesId;

    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    @Column(name = "product", nullable = false, length = 100)
    private String product;

    @Column(name = "end_date", nullable = false)
    private LocalDate endDate;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}
