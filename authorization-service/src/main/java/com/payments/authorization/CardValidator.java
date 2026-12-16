package com.payments.authorization;

import com.payments.common.CardTokens;
import com.payments.common.ResponseCode;
import java.time.YearMonth;
import java.util.Optional;

/** First step of authorization: basic card checks before anyone else is called. */
public final class CardValidator {
    private CardValidator() {
    }

    /** Returns a decline code, or empty when the card looks fine. */
    public static Optional<ResponseCode> validate(String cardToken, int expiryMonth, int expiryYear, YearMonth now) {
        if (!CardTokens.passesLuhn(cardToken)) {
            return Optional.of(ResponseCode.INVALID_CARD);
        }
        if (expiryMonth < 1 || expiryMonth > 12 || YearMonth.of(expiryYear, expiryMonth).isBefore(now)) {
            return Optional.of(ResponseCode.EXPIRED_CARD);
        }
        return Optional.empty();
    }
}
