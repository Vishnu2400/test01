package com.payments.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TrafficMixTest {

    @Test
    void goodCardsMatchTheIssuerSeed() {
        assertThat(CardCatalog.GOOD).hasSize(200);
        // First generated cards in mock-issuer V2__seed_cards.sql
        assertThat(CardCatalog.GOOD.get(0)).isEqualTo("tok_4100000000000001");
        assertThat(CardCatalog.GOOD.get(1)).isEqualTo("tok_4100000000079195");
        assertThat(CardCatalog.GOOD).allMatch(t -> CardCatalog.luhn(t.substring(4)));
    }

    @Test
    void mixIsRoughly85_10_3_2() {
        Map<TrafficMix.Kind, Integer> counts = new EnumMap<>(TrafficMix.Kind.class);
        Random r = new Random(42);
        int n = 100_000;
        for (int i = 0; i < n; i++) {
            counts.merge(TrafficMix.pickKind(r.nextDouble()), 1, Integer::sum);
        }
        assertThat(counts.get(TrafficMix.Kind.APPROVE) / (double) n).isBetween(0.84, 0.86);
        assertThat(counts.get(TrafficMix.Kind.DECLINE) / (double) n).isBetween(0.09, 0.11);
        assertThat(counts.get(TrafficMix.Kind.FRAUD) / (double) n).isBetween(0.025, 0.035);
        assertThat(counts.get(TrafficMix.Kind.ERROR) / (double) n).isBetween(0.015, 0.025);
    }

    @Test
    void amountsStayInsideTheMerchantRange() {
        var m = new SimulatorProperties.MerchantProfile("m", "k", 1, new BigDecimal("2.50"), new BigDecimal("25.00"));
        for (int i = 0; i < 1000; i++) {
            BigDecimal a = TrafficMix.randomAmount(m);
            assertThat(a).isBetween(new BigDecimal("2.50"), new BigDecimal("25.00"));
            assertThat(a.scale()).isEqualTo(2);
        }
    }

    @Test
    void everyScenarioHasAUniqueName() {
        assertThat(Scenario.values()).extracting(Scenario::id).doesNotHaveDuplicates().contains(
                "issuer-slow", "issuer-down", "auth-db-pool", "ledger-consumer-crash", "duplicate-payments",
                "settlement-rounding", "hold-leak", "fraud-memory-leak", "webhook-down", "missing-ledger-entry");
    }
}
