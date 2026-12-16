package com.payments.payment;

import com.payments.common.logging.TraceIds;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Outbox poller: picks up unsent events (FOR UPDATE SKIP LOCKED, so several instances can run),
 * sends them to Kafka and marks them published. If Kafka is down the transaction rolls back and
 * the events are tried again on the next poll. Delivery is at-least-once; consumers dedupe by eventId.
 */
@Component
@ConditionalOnProperty(name = "payments.outbox.enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
public class OutboxPublisher {
    private final OutboxRepository outbox;
    private final KafkaTemplate<String, String> kafka;
    private final Tracer tracer = GlobalOpenTelemetry.getTracer("payment-outbox");
    private final AtomicLong pending = new AtomicLong();

    public OutboxPublisher(OutboxRepository outbox, KafkaTemplate<String, String> kafka, MeterRegistry registry) {
        this.outbox = outbox;
        this.kafka = kafka;
        Gauge.builder("outbox_pending_events", pending, AtomicLong::get)
                .description("Outbox events not yet sent to Kafka").register(registry);
    }

    @Scheduled(fixedDelayString = "${payments.outbox.poll-interval:PT0.25S}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> batch = outbox.lockUnpublished(200);
        if (batch.isEmpty()) {
            return;
        }
        List<CompletableFuture<?>> sends = new ArrayList<>(batch.size());
        for (OutboxEvent e : batch) {
            try (Scope parent = TraceIds.activate(e.getTraceParent())) {
                Span span = tracer.spanBuilder("outbox publish " + e.getEventType()).startSpan();
                try (Scope s = span.makeCurrent()) {
                    sends.add(kafka.send(e.getTopic(), e.getMessageKey(), e.getPayload())
                            .whenComplete((r, ex) -> span.end()));
                }
            }
        }
        try {
            CompletableFuture.allOf(sends.toArray(CompletableFuture[]::new)).get(10, TimeUnit.SECONDS);
        } catch (Exception ex) {
            log.error("Kafka send failed, {} outbox events will be retried", batch.size(), ex);
            throw new IllegalStateException("Outbox publish failed", ex);
        }
        Instant now = Instant.now();
        batch.forEach(e -> e.setPublishedAt(now));
        log.debug("Published {} outbox events", batch.size());
    }

    @Scheduled(fixedDelay = 10000)
    public void refreshPendingGauge() {
        try {
            pending.set(outbox.countUnpublished());
        } catch (Exception ignored) {
            // keep last value
        }
    }

    @Scheduled(fixedDelay = 3600000, initialDelay = 60000)
    @Transactional
    public void cleanup() {
        int n = outbox.deletePublishedBefore(Instant.now().minus(1, ChronoUnit.DAYS));
        if (n > 0) {
            log.info("Deleted {} old published outbox events", n);
        }
    }
}
