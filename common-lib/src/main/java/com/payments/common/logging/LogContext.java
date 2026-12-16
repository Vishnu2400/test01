package com.payments.common.logging;

import java.util.UUID;
import org.slf4j.MDC;

/**
 * Puts paymentId and merchantId into the logging MDC so every log line carries them.
 * Use with try-with-resources: {@code try (var ctx = LogContext.of(paymentId, merchantId)) { ... }}
 */
public final class LogContext implements AutoCloseable {
    public static final String PAYMENT_ID = "paymentId";
    public static final String MERCHANT_ID = "merchantId";

    private final String previousPayment;
    private final String previousMerchant;

    private LogContext(String paymentId, String merchantId) {
        previousPayment = MDC.get(PAYMENT_ID);
        previousMerchant = MDC.get(MERCHANT_ID);
        put(PAYMENT_ID, paymentId);
        put(MERCHANT_ID, merchantId);
    }

    public static LogContext of(UUID paymentId, String merchantId) {
        return new LogContext(paymentId == null ? null : paymentId.toString(), merchantId);
    }

    public static LogContext of(String paymentId, String merchantId) {
        return new LogContext(paymentId, merchantId);
    }

    private static void put(String key, String value) {
        if (value != null) {
            MDC.put(key, value);
        }
    }

    private static void restore(String key, String value) {
        if (value == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, value);
        }
    }

    @Override
    public void close() {
        restore(PAYMENT_ID, previousPayment);
        restore(MERCHANT_ID, previousMerchant);
    }
}
