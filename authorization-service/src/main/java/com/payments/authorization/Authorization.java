package com.payments.authorization;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "authorizations")
@Getter
@Setter
@NoArgsConstructor
public class Authorization {
    public static final String PENDING = "PENDING";
    public static final String APPROVED = "APPROVED";
    public static final String DECLINED = "DECLINED";

    @Id
    private UUID id;
    private UUID paymentId;
    private String merchantId;
    private String cardTokenMasked;
    private BigDecimal amount;
    private String currency;
    private String status;
    private String responseCode;
    private String authCode;
    private Integer riskScore;
    private String fraudDecision;
    private UUID issuerAuthId;
    private Instant createdAt;
    private Instant updatedAt;
}
