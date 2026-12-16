package com.payments.ledger;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes one balanced journal per business event. The event ID is recorded in processed_events in
 * the same transaction, so a redelivered Kafka message is never booked twice.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class LedgerWriter {
    private final JdbcTemplate jdbc;
    private final MeterRegistry registry;

    @Transactional
    public boolean post(UUID eventId, UUID paymentId, String merchantId, String currency, String entryType,
                        List<Posting> postings) {
        if (!LedgerRules.isBalanced(postings)) {
            throw new IllegalStateException("Unbalanced journal for event " + eventId + ": " + postings);
        }
        int fresh = jdbc.update("INSERT INTO processed_events (event_id) VALUES (?) ON CONFLICT DO NOTHING", eventId);
        if (fresh == 0) {
            log.debug("Event {} already booked, skipping", eventId);
            return false;
        }
        UUID journalId = UUID.randomUUID();
        for (Posting p : postings) {
            jdbc.update("""
                    INSERT INTO ledger_entries (journal_id, event_id, payment_id, merchant_id, account_code, direction,
                                                amount, currency, entry_type)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    journalId, eventId, paymentId, merchantId, p.accountCode(), p.direction().name(), p.amount(),
                    currency, entryType);
        }
        Counter.builder("ledger_journals_total").tag("entry_type", entryType).register(registry).increment();
        return true;
    }
}
