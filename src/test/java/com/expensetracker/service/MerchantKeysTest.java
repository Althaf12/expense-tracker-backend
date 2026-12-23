package com.expensetracker.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MerchantKeysTest {

    @Test
    void bankNarrations() {
        assertThat(MerchantKeys.of("UPI-SWIGGY-12345@ybl")).hasValue("SWIGGY");
        assertThat(MerchantKeys.of("POS 4521 AMAZON PAY")).hasValue("AMAZON");
        assertThat(MerchantKeys.of("NEFT DR-HDFC0001-RENT")).hasValue("HDFC");
        assertThat(MerchantKeys.of("Zomato order")).hasValue("ZOMATO");
        assertThat(MerchantKeys.of("ACH D- TO BSE LIMITED")).hasValue("BSE");
    }

    @Test
    void merchantKeyOfUnusableNames() {
        assertThat(MerchantKeys.of("123 456")).isEmpty();
        assertThat(MerchantKeys.of("UPI-")).isEmpty();
        assertThat(MerchantKeys.of("")).isEmpty();
        assertThat(MerchantKeys.of(null)).isEmpty();
        assertThat(MerchantKeys.of("ab")).isEmpty();
    }
}
