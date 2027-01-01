package com.expensetracker.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "users")
public class User {

    @Id
    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    @Column(name = "email", nullable = true, length = 255)
    private String email;

    @Column(name = "status", nullable = false, length = 10)
    private String status; // ACTIVE, INACTIVE

    @Column(name = "last_seen_at", nullable = false)
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime lastSeenAt;

    @Column(name = "created_at", nullable = false)
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;

    @Column(name = "current_closing_balance", precision = 10, scale = 2)
    private BigDecimal currentClosingBalance = BigDecimal.ZERO;

    /** What the bank balance counts from: it is this plus every income, minus every expense, plus every refund. */
    @Column(name = "bank_opening", nullable = false, precision = 12, scale = 2)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private BigDecimal bankOpening = BigDecimal.ZERO;

    /** The last line of the last statement that was added. */
    @Column(name = "statement_ref", length = 64)
    @com.fasterxml.jackson.annotation.JsonIgnore
    private String statementRef;

    @PrePersist
    public void prePersist() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.lastSeenAt == null) {
            this.lastSeenAt = LocalDateTime.now();
        }
        if (this.status == null) {
            this.status = "ACTIVE";
        }
    }
}
