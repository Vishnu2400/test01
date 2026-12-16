package com.payments.settlement;

import com.payments.common.Topics;
import com.payments.common.events.PaymentEvent;
import com.payments.common.kafka.EventJson;
import com.payments.common.logging.LogContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Collects captures and refunds as pending settlement items (batch_id is null until a batch runs). */
@Component
@RequiredArgsConstructor
@Slf4j
public class CapturedPaymentsListener {
    private final JdbcTemplate jdbc;

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "settlement-service")
    public void onPaymentEvent(String message) {
        PaymentEvent e = EventJson.read(message, PaymentEvent.class);
        String type = switch (e.eventType()) {
            case PAYMENT_CAPTURED -> "SALE";
            case PAYMENT_REFUNDED -> "REFUND";
            default -> null;
        };
        if (type == null) {
            return;
        }
        try (var ctx = LogContext.of(e.paymentId(), e.merchantId())) {
            jdbc.update("""
                    INSERT INTO settlement_items (id, source_event_id, payment_id, merchant_id, type, amount, currency,
                                                  idempotency_key)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (source_event_id) DO NOTHING""",
                    UUID.randomUUID(), e.eventId(), e.paymentId(), e.merchantId(), type, e.eventAmount(), e.currency(),
                    e.idempotencyKey());
            log.debug("Queued {} of {} for settlement", type, e.eventAmount());
        }
    }
}
