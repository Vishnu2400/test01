package com.payments.common.events;

public enum PaymentEventType {
    PAYMENT_AUTHORIZED,
    PAYMENT_DECLINED,
    PAYMENT_FAILED,
    PAYMENT_CAPTURED,
    PAYMENT_REFUNDED,
    PAYMENT_SETTLED
}
