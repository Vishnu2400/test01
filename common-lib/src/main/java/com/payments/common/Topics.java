package com.payments.common;

/** Kafka topic names used across the platform. Every topic has a matching ".dlq" dead letter topic. */
public final class Topics {
    public static final String PAYMENT_EVENTS = "payment.events";
    public static final String AUTH_EVENTS = "auth.events";
    public static final String SETTLEMENT_EVENTS = "settlement.events";
    public static final String NOTIFICATIONS = "notifications";
    public static final String DLQ_SUFFIX = ".dlq";

    private Topics() {
    }

    public static String dlq(String topic) {
        return topic + DLQ_SUFFIX;
    }
}
