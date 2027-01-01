package com.expensetracker.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "expenses")
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "expenses_id")
    private Integer expensesId;

    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    @Column(name = "expense_name", length = 100)
    private String expenseName;

    @Column(name = "expense_amount", precision = 10, scale = 2)
    private BigDecimal expenseAmount;

    @Column(name = "user_expense_category_id", nullable = false)
    private Integer userExpenseCategoryId;

    /**
     * Read-only join to {@link UserExpenseCategory} used exclusively
     * for server-side sorting by category name via JPA path traversal.
     * All writes still go through {@code userExpenseCategoryId}.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_expense_category_id", insertable = false, updatable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @JsonIgnore
    private UserExpenseCategory categoryEntity;

    @Column(name = "last_update_tmstp", columnDefinition = "TIMESTAMP")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime lastUpdateTmstp;

    @Column(name = "expense_date")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate expenseDate;

    /** The bank statement line it came from or was matched with; null when there is none. */
    @Column(name = "bank_ref", length = 64)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String bankRef;

    @PrePersist
    public void prePersist() {
        if (this.lastUpdateTmstp == null) {
            this.lastUpdateTmstp = LocalDateTime.now();
        }
    }

    @PreUpdate
    public void preUpdate() {
        this.lastUpdateTmstp = LocalDateTime.now();
    }

}
