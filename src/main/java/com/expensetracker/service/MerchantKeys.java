package com.expensetracker.service;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The merchant word in an expense name, so "UPI-SWIGGY-12345@ybl" and "Swiggy order" both give SWIGGY.
 * Used to learn category rules and to group top merchants.
 */
public final class MerchantKeys {

    /** Words banks put around the merchant: payment rails, directions, channels */
    private static final Set<String> NOISE = Set.of(
            "UPI", "POS", "NEFT", "IMPS", "ACH", "RTGS", "ATM", "NWD", "BIL", "ONL", "INB", "MB", "IB", "TO", "FROM",
            "DR", "CR", "PAY", "PAYMENT", "REF", "TXN");

    private MerchantKeys() {}

    public static Optional<String> of(String name) {
        if (name == null) return Optional.empty();
        for (String word : name.toUpperCase(Locale.ROOT).split("[^A-Z]+")) {
            if (word.length() >= 3 && !NOISE.contains(word)) return Optional.of(word);
        }
        return Optional.empty();
    }
}
