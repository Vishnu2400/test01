package com.payments.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CardTokensTest {

    @Test
    void validTestCardPassesLuhn() {
        assertThat(CardTokens.passesLuhn("tok_4111111111111111")).isTrue();
        assertThat(CardTokens.passesLuhn("tok_5555555555554444")).isTrue();
    }

    @Test
    void changedDigitFailsLuhn() {
        assertThat(CardTokens.passesLuhn("tok_4111111111111112")).isFalse();
    }

    @Test
    void malformedTokenIsRejected() {
        assertThat(CardTokens.isWellFormed("4111111111111111")).isFalse();
        assertThat(CardTokens.isWellFormed("tok_abc")).isFalse();
        assertThat(CardTokens.passesLuhn(null)).isFalse();
    }

    @Test
    void maskHidesMiddleDigits() {
        assertThat(CardTokens.mask("tok_4111111111111111")).isEqualTo("tok_411111******1111");
    }

    @Test
    void responseCodeLookup() {
        assertThat(ResponseCode.fromCode("51")).isEqualTo(ResponseCode.INSUFFICIENT_FUNDS);
        assertThat(ResponseCode.APPROVED.isApproved()).isTrue();
    }
}
