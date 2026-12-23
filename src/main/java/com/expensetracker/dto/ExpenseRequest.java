package com.expensetracker.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ExpenseRequest {
    private Integer expensesId; // optional for updates
    private String userId;
    private String expenseName;
    private BigDecimal expenseAmount;
    private Integer userExpenseCategoryId;
    private LocalDate expenseDate;
    /** Tag names. Null leaves the tags as they are; an empty list removes them. */
    private java.util.List<String> tags;
}