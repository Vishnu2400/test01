package com.payments.payment;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Event waiting to be sent to Kafka. Written in the same transaction as the state change. */
@Entity
@Table(name = "outbox")
@Getter
@Setter
@NoArgsConstructor
public class OutboxEvent {
    @Id
    private UUID id;
    private UUID aggregateId;
    private String eventType;
    private String topic;
    private String messageKey;
    private String payload;
    private String traceParent;
    private Instant createdAt;
    private Instant publishedAt;
}
