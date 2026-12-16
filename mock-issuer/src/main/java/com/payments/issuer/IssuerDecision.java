package com.payments.issuer;

import com.payments.common.ResponseCode;
import java.math.BigDecimal;
import java.time.YearMonth;

/** The issuer's approve/decline rules, kept free of I/O so they are easy to test. */
public final class IssuerDecision {
    private IssuerDecision() {
    }

    public record Card(String status, BigDecimal balance, int expiryMonth, int expiryYear) {
    }

    public static ResponseCode decide(Card card, BigDecimal amount, YearMonth now) {
        if (card == null) {
            return ResponseCode.INVALID_CARD;
        }
        if (!"ACTIVE".equals(card.status())) {
            return ResponseCode.DO_NOT_HONOR;
        }
        if (YearMonth.of(card.expiryYear(), card.expiryMonth()).isBefore(now)) {
            return ResponseCode.EXPIRED_CARD;
        }
        if (card.balance().compareTo(amount) < 0) {
            return ResponseCode.INSUFFICIENT_FUNDS;
        }
        return ResponseCode.APPROVED;
    }
}
