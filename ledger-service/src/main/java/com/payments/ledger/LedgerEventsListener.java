package com.payments.ledger;

import com.payments.common.Topics;
import com.payments.common.events.PaymentEvent;
import com.payments.common.events.SettlementEvent;
import com.payments.common.flags.FeatureFlags;
import com.payments.common.kafka.EventJson;
import com.payments.common.logging.LogContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class LedgerEventsListener {
    /** Scenario 4: a parsing bug makes some messages throw. They are retried, then sent to the DLQ. */
    public static final String FLAG_CONSUMER_BUG = "ledger.consumer-bug";
    /** Scenario 10: a bug silently drops some capture postings. Recon finds the gap. */
    public static final String FLAG_SKIP_ENTRIES = "ledger.skip-entries";

    private final LedgerWriter writer;
    private final FeatureFlags flags;
    private final MeterRegistry registry;

    @KafkaListener(topics = Topics.PAYMENT_EVENTS, groupId = "ledger-service")
    public void onPaymentEvent(String message) {
        PaymentEvent e = EventJson.read(message, PaymentEvent.class);
        try (var ctx = LogContext.of(e.paymentId(), e.merchantId())) {
            if (flags.isOn(FLAG_CONSUMER_BUG) && Math.floorMod(e.paymentId().hashCode(), 5) == 0) {
                throw new IllegalArgumentException("Cannot parse amount '" + e.eventAmount() + "' (failure flag "
                        + FLAG_CONSUMER_BUG + ")");
            }
            switch (e.eventType()) {
                case PAYMENT_CAPTURED -> {
                    if (flags.isOn(FLAG_SKIP_ENTRIES) && Math.floorMod(e.paymentId().hashCode(), 5) == 0) {
                        Counter.builder("ledger_events_skipped_total").register(registry).increment();
                        log.debug("Capture not booked (failure flag {})", FLAG_SKIP_ENTRIES);
                        return;
                    }
                    if (writer.post(e.eventId(), e.paymentId(), e.merchantId(), e.currency(), "CAPTURE",
                            LedgerRules.capture(e.eventAmount()))) {
                        log.info("Booked capture of {} {}", e.eventAmount(), e.currency());
                    }
                }
                case PAYMENT_REFUNDED -> {
                    if (writer.post(e.eventId(), e.paymentId(), e.merchantId(), e.currency(), "REFUND",
                            LedgerRules.refund(e.eventAmount()))) {
                        log.info("Booked refund of {} {}", e.eventAmount(), e.currency());
                    }
                }
                default -> {
                    // authorizations, declines and settled markers move no money in the ledger
                }
            }
        }
    }

    @KafkaListener(topics = Topics.SETTLEMENT_EVENTS, groupId = "ledger-service")
    public void onSettlementEvent(String message) {
        SettlementEvent e = EventJson.read(message, SettlementEvent.class);
        if (!SettlementEvent.BATCH_ITEMS.equals(e.eventType())) {
            return;
        }
        for (SettlementEvent.Item item : e.items()) {
            // One deterministic event ID per item, so a redelivered chunk is not booked twice.
            UUID itemEventId = UUID.nameUUIDFromBytes((e.batchId() + ":" + item.paymentId() + ":" + item.type())
                    .getBytes(StandardCharsets.UTF_8));
            if ("SALE".equals(item.type()) && item.fee().signum() > 0) {
                writer.post(itemEventId, item.paymentId(), item.merchantId(), item.currency(), "SETTLEMENT_FEE",
                        LedgerRules.settlementFee(item.fee()));
            } else if ("REFUND".equals(item.type())) {
                writer.post(itemEventId, item.paymentId(), item.merchantId(), item.currency(), "REFUND_NETTING",
                        LedgerRules.refundNetting(item.amount()));
            }
        }
        log.info("Booked settlement fees and refund netting for batch {} ({} items)", e.batchId(), e.items().size());
    }
}
