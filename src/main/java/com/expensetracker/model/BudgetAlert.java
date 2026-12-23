package com.expensetracker.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** A budget threshold (80 or 100) reached in a month; its key stops a second email. */
@Entity
@Table(name = "budget_alerts")
@IdClass(BudgetAlert.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class BudgetAlert {

    public record Key(Integer budgetId, Short alertYear, Byte alertMonth, Short threshold) implements java.io.Serializable {}

    @Id
    @Column(name = "budget_id")
    private Integer budgetId;

    @Id
    @Column(name = "alert_year")
    private Short alertYear;

    @Id
    @Column(name = "alert_month")
    private Byte alertMonth;

    @Id
    @Column(name = "threshold")
    private Short threshold;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public BudgetAlert(Integer budgetId, int year, int month, int threshold) {
        this.budgetId = budgetId;
        this.alertYear = (short) year;
        this.alertMonth = (byte) month;
        this.threshold = (short) threshold;
    }
}
