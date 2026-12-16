package com.payments.notification;

import com.payments.common.Topics;
import com.payments.common.dto.MerchantDto;
import com.payments.common.events.PaymentEvent;
import com.payments.common.kafka.EventJson;
import com.payments.common.logging.LogContext;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Turns each payment event into a webhook job: a webhook_deliveries row plus a message on the
 * notifications topic. The event ID makes this idempotent.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventsListener {
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final MerchantDirectory merchants;

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "notification-service")
    public void onPaymentEvent(String message) throws Exception {
        PaymentEvent e = EventJson.read(message, PaymentEvent.class);
        try (var ctx = LogContext.of(e.paymentId(), e.merchantId())) {
            MerchantDto merchant = merchants.get(e.merchantId());
            UUID deliveryId = UUID.randomUUID();
            int inserted = jdbc.update("""
                    INSERT INTO webhook_deliveries (id, event_id, payment_id, merchant_id, url, event_type, payload, status)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING') ON CONFLICT (event_id) DO NOTHING""",
                    deliveryId, e.eventId(), e.paymentId(), e.merchantId(), merchant.webhookUrl(), e.eventType().name(),
                    message);
            if (inserted == 0) {
                return;
            }
            WebhookJob job = new WebhookJob(deliveryId, e.paymentId(), e.merchantId(), merchant.webhookUrl(),
                    e.eventType().name(), message);
            kafka.send(Topics.NOTIFICATIONS, e.paymentId().toString(), EventJson.write(job)).get();
            log.debug("Queued webhook {} for {}", e.eventType(), merchant.webhookUrl());
        }
    }
}
