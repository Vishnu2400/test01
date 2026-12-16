package com.payments.ledger;

import java.math.BigDecimal;

/** One side of a journal: a debit or a credit on one account. Amount is always positive. */
public record Posting(String accountCode, Direction direction, BigDecimal amount) {
    public enum Direction { DEBIT, CREDIT }

    public static Posting debit(String account, BigDecimal amount) {
        return new Posting(account, Direction.DEBIT, amount);
    }

    public static Posting credit(String account, BigDecimal amount) {
        return new Posting(account, Direction.CREDIT, amount);
    }

    /** Debits count positive, credits negative. A balanced journal sums to zero. */
    public BigDecimal signed() {
        return direction == Direction.DEBIT ? amount : amount.negate();
    }
}
