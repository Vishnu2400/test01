package com.payments.issuer;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.ResponseCode;
import java.math.BigDecimal;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class IssuerDecisionTest {
    private static final YearMonth NOW = YearMonth.of(2026, 6);

    private IssuerDecision.Card card(String status, String balance, int month, int year) {
        return new IssuerDecision.Card(status, new BigDecimal(balance), month, year);
    }

    @Test
    void approvesWhenFundsAvailable() {
        assertThat(IssuerDecision.decide(card("ACTIVE", "100", 12, 2030), new BigDecimal("99.99"), NOW))
                .isEqualTo(ResponseCode.APPROVED);
    }

    @Test
    void declinesForEachReason() {
        assertThat(IssuerDecision.decide(null, BigDecimal.ONE, NOW)).isEqualTo(ResponseCode.INVALID_CARD);
        assertThat(IssuerDecision.decide(card("BLOCKED", "100", 12, 2030), BigDecimal.ONE, NOW))
                .isEqualTo(ResponseCode.DO_NOT_HONOR);
        assertThat(IssuerDecision.decide(card("ACTIVE", "100", 1, 2024), BigDecimal.ONE, NOW))
                .isEqualTo(ResponseCode.EXPIRED_CARD);
        assertThat(IssuerDecision.decide(card("ACTIVE", "0.50", 12, 2030), BigDecimal.ONE, NOW))
                .isEqualTo(ResponseCode.INSUFFICIENT_FUNDS);
    }
}
