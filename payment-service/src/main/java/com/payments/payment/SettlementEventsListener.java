package com.payments.payment;

import com.payments.common.Topics;
import com.payments.common.events.SettlementEvent;
import com.payments.common.kafka.EventJson;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Marks payments SETTLED when the Settlement Service has included them in a batch. */
@Component
@RequiredArgsConstructor
@Slf4j
public class SettlementEventsListener {
    private final PaymentTransactions tx;

    @KafkaListener(topics = Topics.SETTLEMENT_EVENTS, groupId = "payment-service")
    public void onSettlementEvent(String message) {
        SettlementEvent event = EventJson.read(message, SettlementEvent.class);
        if (!SettlementEvent.BATCH_ITEMS.equals(event.eventType())) {
            return;
        }
        int settled = 0;
        for (SettlementEvent.Item item : event.items()) {
            if ("SALE".equals(item.type())) {
                tx.markSettled(item.paymentId());
                settled++;
            }
        }
        log.info("Batch {}: processed {} settled sales", event.batchId(), settled);
    }
}
