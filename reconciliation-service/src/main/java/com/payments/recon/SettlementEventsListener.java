package com.payments.recon;

import com.payments.common.Topics;
import com.payments.common.events.SettlementEvent;
import com.payments.common.kafka.EventJson;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Starts a recon run as soon as a settlement batch is complete. */
@Component
@RequiredArgsConstructor
public class SettlementEventsListener {
    private final ReconService recon;

    @KafkaListener(topics = Topics.SETTLEMENT_EVENTS, groupId = "reconciliation-service")
    public void onSettlementEvent(String message) {
        SettlementEvent e = EventJson.read(message, SettlementEvent.class);
        if (SettlementEvent.BATCH_COMPLETED.equals(e.eventType())) {
            recon.reconcile(e.batchId());
        }
    }
}
