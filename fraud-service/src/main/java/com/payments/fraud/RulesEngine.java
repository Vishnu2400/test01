package com.payments.fraud;

import com.payments.common.dto.FraudCheckRequest;
import com.payments.common.dto.FraudCheckResponse;
import com.payments.common.dto.FraudDecision;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure rules engine: no I/O, easy to unit test. Each rule adds to the risk score.
 * Score at or above blockScore is BLOCK, at or above reviewScore is REVIEW, else ALLOW.
 */
public class RulesEngine {
    private final FraudProperties props;

    public RulesEngine(FraudProperties props) {
        this.props = props;
    }

    /** Facts looked up by the caller (Redis, database) before the rules run. */
    public record Facts(long paymentsThisMinute, boolean blockedCountry, boolean blockedCard) {
    }

    public FraudCheckResponse evaluate(FraudCheckRequest req, Facts facts) {
        int score = 0;
        List<String> reasons = new ArrayList<>();

        if (facts.blockedCard()) {
            score += 100;
            reasons.add("BLOCKED_CARD");
        }
        if (facts.blockedCountry()) {
            score += 100;
            reasons.add("BLOCKED_COUNTRY");
        }
        BigDecimal max = props.maxAmount();
        if (req.amount().compareTo(max.multiply(BigDecimal.TWO)) > 0) {
            score += 80;
            reasons.add("AMOUNT_VERY_HIGH");
        } else if (req.amount().compareTo(max) > 0) {
            score += 40;
            reasons.add("AMOUNT_HIGH");
        }
        if (facts.paymentsThisMinute() > props.velocityLimit()) {
            score += 50;
            reasons.add("VELOCITY");
        }

        score = Math.min(score, 100);
        FraudDecision decision = score >= props.blockScore() ? FraudDecision.BLOCK
                : score >= props.reviewScore() ? FraudDecision.REVIEW
                : FraudDecision.ALLOW;
        return new FraudCheckResponse(req.paymentId(), score, decision, reasons);
    }
}
