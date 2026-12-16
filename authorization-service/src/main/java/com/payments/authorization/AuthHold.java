package com.payments.authorization;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Money reserved on the card while a payment waits for capture. */
@Entity
@Table(name = "auth_holds")
@Getter
@Setter
@NoArgsConstructor
public class AuthHold {
    public static final String PENDING = "PENDING";
    public static final String ACTIVE = "ACTIVE";
    public static final String RELEASED = "RELEASED";
    public static final String CAPTURED = "CAPTURED";
    public static final String EXPIRED = "EXPIRED";

    @Id
    private UUID id;
    private UUID authorizationId;
    private UUID paymentId;
    private BigDecimal amount;
    private String currency;
    private String status;
    private Instant expiresAt;
    private Instant createdAt;
    private Instant updatedAt;
}
