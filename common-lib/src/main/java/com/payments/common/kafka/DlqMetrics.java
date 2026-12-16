package com.payments.common.kafka;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

/** Counts messages sent to dead letter topics: kafka_dlq_messages_total{topic="..."}. */
public class DlqMetrics {
    private final MeterRegistry registry;

    public DlqMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    public void increment(String dlqTopic) {
        Counter.builder("kafka_dlq_messages_total")
                .tag("topic", dlqTopic)
                .description("Messages sent to a dead letter topic")
                .register(registry)
                .increment();
    }
}
