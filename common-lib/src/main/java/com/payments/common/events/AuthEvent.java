package com.payments.common.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Event published on auth.events by the Authorization Service for every decision. */
public record AuthEvent(
        UUID eventId,
        String eventType,
        UUID authorizationId,
        UUID paymentId,
        String merchantId,
        BigDecimal amount,
        String currency,
        String responseCode,
        Integer riskScore,
        Instant occurredAt) {

    public static final String AUTH_APPROVED = "AUTH_APPROVED";
    public static final String AUTH_DECLINED = "AUTH_DECLINED";
}
