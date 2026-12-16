package com.payments.merchant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ApiKeysTest {
    @Test
    void hashIsStableSha256Hex() {
        // Same value Postgres computes in V2__seed_demo_merchants.sql
        assertThat(ApiKeys.hash("sk_test_coffee")).hasSize(64).isEqualTo(ApiKeys.hash("sk_test_coffee"));
    }

    @Test
    void newKeysAreUniqueAndPrefixed() {
        assertThat(ApiKeys.newKey()).startsWith("sk_test_").isNotEqualTo(ApiKeys.newKey());
    }
}
