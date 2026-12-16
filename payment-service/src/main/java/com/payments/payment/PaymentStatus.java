package com.payments.payment;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Payment states and the only transitions allowed between them. */
public enum PaymentStatus {
    CREATED, AUTHORIZED, DECLINED, CAPTURED, SETTLED, REFUNDED, FAILED;

    private static final Map<PaymentStatus, Set<PaymentStatus>> ALLOWED = Map.of(
            CREATED, EnumSet.of(AUTHORIZED, DECLINED, FAILED),
            AUTHORIZED, EnumSet.of(CAPTURED),
            CAPTURED, EnumSet.of(SETTLED, REFUNDED),
            SETTLED, EnumSet.of(REFUNDED),
            DECLINED, EnumSet.noneOf(PaymentStatus.class),
            REFUNDED, EnumSet.noneOf(PaymentStatus.class),
            FAILED, EnumSet.noneOf(PaymentStatus.class));

    public boolean canTransitionTo(PaymentStatus target) {
        return ALLOWED.get(this).contains(target);
    }
}
