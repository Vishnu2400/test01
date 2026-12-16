package com.payments.authorization;

import com.payments.common.Topics;
import com.payments.common.events.PaymentEvent;
import com.payments.common.events.PaymentEventType;
import com.payments.common.kafka.EventJson;
import com.payments.common.logging.LogContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** When a payment is captured the hold has done its job: mark it CAPTURED. */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventsListener {
    private final AuthorizationStore store;

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "authorization-service")
    public void onPaymentEvent(String message) {
        PaymentEvent event = EventJson.read(message, PaymentEvent.class);
        if (event.eventType() == PaymentEventType.PAYMENT_CAPTURED) {
            try (var ctx = LogContext.of(event.paymentId(), event.merchantId())) {
                store.markHoldCaptured(event.paymentId());
                log.debug("Hold captured");
            }
        }
    }
}
