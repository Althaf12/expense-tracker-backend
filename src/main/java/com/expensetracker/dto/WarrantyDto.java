package com.expensetracker.dto;

import java.time.LocalDate;

public final class WarrantyDto {

    private WarrantyDto() {}

    /** {@code product} left out or blank takes the expense's name. {@code endDate} is the last day covered. */
    public record WarrantyRequest(String product, LocalDate endDate) {}

    /** {@code attachmentCount}: receipts and warranty cards on the expense. */
    public record WarrantyView(Integer id, Integer expenseId, String product, LocalDate endDate, String expenseName,
                               LocalDate purchaseDate, int attachmentCount) {}
}
