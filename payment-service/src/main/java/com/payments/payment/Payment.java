package com.payments.payment;

import com.payments.common.web.ApiException;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "payments")
@Getter
@Setter
@NoArgsConstructor
public class Payment {
    @Id
    private UUID id;
    private String merchantId;
    private BigDecimal amount;
    private String currency;
    private String cardToken;
    private String cardTokenMasked;
    private int expiryMonth;
    private int expiryYear;
    private String country;
    private String description;
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private String responseCode;
    private String responseMessage;
    private String authCode;
    private UUID authorizationId;
    private BigDecimal capturedAmount;
    private BigDecimal refundedAmount;
    private String idempotencyKey;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private long version;

    /** Moves to a new state, or throws 409 if the state machine does not allow it. */
    public PaymentStatus transitionTo(PaymentStatus target) {
        if (!status.canTransitionTo(target)) {
            throw ApiException.conflict("INVALID_STATE",
                    "Payment " + id + " cannot move from " + status + " to " + target);
        }
        PaymentStatus from = status;
        status = target;
        updatedAt = Instant.now();
        return from;
    }
}
