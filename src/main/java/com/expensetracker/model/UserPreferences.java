package com.expensetracker.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "user_preferences", uniqueConstraints = {@UniqueConstraint(columnNames = {"user_id"})})
public class UserPreferences {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_preferences_id")
    private Integer userPreferencesId;

    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    @Column(name = "font_size", length = 1)
    private String fontSize; // S, M, L

    @Column(name = "currency_code", length = 3)
    private String currencyCode; // e.g., INR

    @Column(name = "theme", length = 1)
    private String theme; // D or L

    @Column(name = "last_update_tmstp")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime lastUpdateTmstp;

    @Column(name = "income_month", length = 1)
    private String incomeMonth; // P or C

    @Column(name = "show_hide_info", length = 1)
    private String showHideInfo; // S or H

    /**
     * AES-encrypted bank statement PDF password.
     * Null when the user has not stored a password.
     * Never returned to the client — see UserPreferencesController.
     */
    @JsonIgnore
    @Column(name = "bank_statement_password", length = 500)
    private String bankStatementPassword;

    /**
     * Day of month (1-31) when the user's monthly cycle ends.
     * Null or 31 = last calendar day of the month (default behavior).
     * Values 29/30 are capped to the actual last day in short months (e.g. Feb).
     */
    @Column(name = "monthly_cycle_date")
    private Integer monthlyCycleDate;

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
