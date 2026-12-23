package com.expensetracker.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One occurrence of a recurring expense that has been posted. Its key stops a second posting. */
@Entity
@Table(name = "recurring_postings")
@IdClass(RecurringPosting.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class RecurringPosting {

    public record Key(Integer recurringId, LocalDate occurrenceDate) implements java.io.Serializable {}

    @Id
    @Column(name = "recurring_id")
    private Integer recurringId;

    @Id
    @Column(name = "occurrence_date")
    private LocalDate occurrenceDate;

    /** The posted expense; null once the user deletes it */
    @Column(name = "expenses_id")
    private Integer expensesId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public RecurringPosting(Integer recurringId, LocalDate occurrenceDate, Integer expensesId) {
        this.recurringId = recurringId;
        this.occurrenceDate = occurrenceDate;
        this.expensesId = expensesId;
    }
}
