package com.payments.settlement;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Fee maths. Kept separate and pure so the rounding rules are easy to test. */
public final class FeeCalculator {
    private FeeCalculator() {
    }

    /** Fee on a sale: amount x rate, rounded half-up to cents. */
    public static BigDecimal fee(BigDecimal amount, BigDecimal rate) {
        return amount.multiply(rate).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * The settled gross amount reported for a sale. Correct version: the sale amount itself.
     * Failure scenario 6 (settlement.rounding-bug): the gross is rebuilt as "net + fee" where the net
     * was truncated instead of rounded, so it is often 0.01 short. Recon then sees an amount mismatch.
     */
    public static BigDecimal reportedGross(BigDecimal amount, BigDecimal rate, boolean roundingBug) {
        if (!roundingBug) {
            return amount;
        }
        BigDecimal truncatedNet = amount.multiply(BigDecimal.ONE.subtract(rate)).setScale(2, RoundingMode.DOWN);
        return truncatedNet.add(fee(amount, rate));
    }
}
