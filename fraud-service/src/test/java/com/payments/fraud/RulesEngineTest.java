package com.payments.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.dto.FraudCheckRequest;
import com.payments.common.dto.FraudDecision;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RulesEngineTest {
    private final RulesEngine engine = new RulesEngine(new FraudProperties(new BigDecimal("5000"), 5, 50, 80));

    private FraudCheckRequest req(String amount) {
        return new FraudCheckRequest(UUID.randomUUID(), "mer_coffee", "tok_4111111111111111",
                new BigDecimal(amount), "USD", "US");
    }

    @Test
    void normalPaymentIsAllowed() {
        var r = engine.evaluate(req("25.00"), new RulesEngine.Facts(1, false, false));
        assertThat(r.decision()).isEqualTo(FraudDecision.ALLOW);
        assertThat(r.riskScore()).isZero();
    }

    @Test
    void blockedCountryIsBlocked() {
        var r = engine.evaluate(req("25.00"), new RulesEngine.Facts(1, true, false));
        assertThat(r.decision()).isEqualTo(FraudDecision.BLOCK);
        assertThat(r.reasons()).contains("BLOCKED_COUNTRY");
    }

    @Test
    void blockedCardIsBlocked() {
        var r = engine.evaluate(req("25.00"), new RulesEngine.Facts(1, false, true));
        assertThat(r.decision()).isEqualTo(FraudDecision.BLOCK);
    }

    @Test
    void velocityAloneIsReviewAndWithHighAmountIsBlocked() {
        assertThat(engine.evaluate(req("6000"), new RulesEngine.Facts(1, false, false)).decision())
                .isEqualTo(FraudDecision.ALLOW);
        assertThat(engine.evaluate(req("6000"), new RulesEngine.Facts(9, false, false)).decision())
                .isEqualTo(FraudDecision.BLOCK);
        assertThat(engine.evaluate(req("25"), new RulesEngine.Facts(9, false, false)).decision())
                .isEqualTo(FraudDecision.REVIEW);
    }

    @Test
    void veryHighAmountIsBlocked() {
        var r = engine.evaluate(req("12000"), new RulesEngine.Facts(1, false, false));
        assertThat(r.decision()).isEqualTo(FraudDecision.BLOCK);
        assertThat(r.reasons()).containsExactly("AMOUNT_VERY_HIGH");
    }
}
