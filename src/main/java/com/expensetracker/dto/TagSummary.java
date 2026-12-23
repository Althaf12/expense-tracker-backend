package com.expensetracker.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One tag with what was spent under it: net of completed adjustments. */
public record TagSummary(String name, int count, BigDecimal total, LocalDate firstDate, LocalDate lastDate) {}
