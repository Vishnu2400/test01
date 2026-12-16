package com.payments.common.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Event published on settlement.events. A batch is sent as several BATCH_ITEMS events (chunks)
 * followed by one BATCH_COMPLETED event that carries the totals.
 */
public record SettlementEvent(
        UUID eventId,
        String eventType,
        UUID batchId,
        List<Item> items,
        BigDecimal totalNet,
        int itemCount,
        Instant occurredAt) {

    public static final String BATCH_ITEMS = "BATCH_ITEMS";
    public static final String BATCH_COMPLETED = "BATCH_COMPLETED";

    public record Item(UUID paymentId, String merchantId, String type, BigDecimal amount, BigDecimal fee, String currency) {
    }
}
