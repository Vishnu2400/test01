package com.payments.payment;

import com.payments.common.Topics;
import com.payments.common.events.PaymentEvent;
import com.payments.common.events.PaymentEventType;
import com.payments.common.kafka.EventJson;
import com.payments.common.logging.TraceIds;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Adds an event to the outbox. Must run inside the caller's transaction. */
@Component
@RequiredArgsConstructor
public class OutboxWriter {
    private final OutboxRepository outbox;

    @Transactional(propagation = Propagation.MANDATORY)
    public void paymentEvent(Payment p, PaymentEventType type, BigDecimal eventAmount) {
        PaymentEvent event = new PaymentEvent(UUID.randomUUID(), type, p.getId(), p.getMerchantId(), p.getAmount(),
                eventAmount, p.getCurrency(), p.getStatus().name(), p.getResponseCode(), p.getAuthorizationId(),
                p.getIdempotencyKey(), p.getCardTokenMasked(), Instant.now());
        OutboxEvent row = new OutboxEvent();
        row.setId(event.eventId());
        row.setAggregateId(p.getId());
        row.setEventType(type.name());
        row.setTopic(Topics.PAYMENT_EVENTS);
        row.setMessageKey(p.getId().toString());
        row.setPayload(EventJson.write(event));
        row.setTraceParent(TraceIds.currentTraceparent());
        row.setCreatedAt(Instant.now());
        outbox.save(row);
    }
}
