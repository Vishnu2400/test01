package com.payments.common.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Event published on payment.events by the Payment Service (through the outbox).
 *
 * @param amount      the original payment amount
 * @param eventAmount the amount this event is about (capture amount, refund amount, ...)
 */
public record PaymentEvent(
        UUID eventId,
        PaymentEventType eventType,
        UUID paymentId,
        String merchantId,
        BigDecimal amount,
        BigDecimal eventAmount,
        String currency,
        String status,
        String responseCode,
        UUID authorizationId,
        String idempotencyKey,
        String cardTokenMasked,
        Instant occurredAt) {
}
