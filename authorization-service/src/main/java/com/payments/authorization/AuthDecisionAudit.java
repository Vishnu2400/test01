package com.payments.authorization;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "auth_decisions_audit")
@Getter
@Setter
@NoArgsConstructor
public class AuthDecisionAudit {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private UUID paymentId;
    private UUID authorizationId;
    private String decision;
    private String responseCode;
    private String steps;
    private Long latencyMs;
    private Instant createdAt;
}
