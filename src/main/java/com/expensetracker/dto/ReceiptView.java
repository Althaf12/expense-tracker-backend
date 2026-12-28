package com.expensetracker.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;

/** {@code kind}: RECEIPT, or WARRANTY for a warranty card. */
public record ReceiptView(Integer id, Integer expenseId, String kind, String contentType, Integer sizeBytes,
                          @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ss")
                          LocalDateTime createdAt) {}
