package com.payments.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.ResponseCode;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;

class CardValidatorTest {
    private static final YearMonth NOW = YearMonth.of(2026, 6);

    @Test
    void goodCardPasses() {
        assertThat(CardValidator.validate("tok_4111111111111111", 12, 2030, NOW)).isEmpty();
    }

    @Test
    void cardExpiringThisMonthIsStillValid() {
        assertThat(CardValidator.validate("tok_4111111111111111", 6, 2026, NOW)).isEmpty();
    }

    @Test
    void luhnFailureIsCode14() {
        assertThat(CardValidator.validate("tok_4111111111111112", 12, 2030, NOW)).contains(ResponseCode.INVALID_CARD);
    }

    @Test
    void expiredCardIsCode54() {
        assertThat(CardValidator.validate("tok_4111111111111111", 5, 2026, NOW)).contains(ResponseCode.EXPIRED_CARD);
    }
}
