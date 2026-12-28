package com.expensetracker.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** A photo or PDF of a receipt or a warranty card. The bytes load only when asked for, so listing receipts stays cheap. */
@Entity
@Table(name = "expense_receipts")
@Getter
@Setter
@NoArgsConstructor
public class ExpenseReceipt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "receipt_id")
    private Integer receiptId;

    @Column(name = "expenses_id", nullable = false)
    private Integer expensesId;

    @Column(name = "user_id", nullable = false, length = 100)
    private String userId;

    /** RECEIPT or WARRANTY */
    @Column(name = "kind", nullable = false, length = 10)
    private String kind = "RECEIPT";

    @Column(name = "content_type", nullable = false, length = 40)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private Integer sizeBytes;

    @Lob
    @Basic(fetch = FetchType.LAZY)
    @Column(name = "data", nullable = false, columnDefinition = "MEDIUMBLOB")
    private byte[] data;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();
}
