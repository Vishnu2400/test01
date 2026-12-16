package com.payments.merchant;

import com.payments.common.dto.MerchantDto;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "merchants")
@Getter
@Setter
@NoArgsConstructor
public class Merchant {
    @Id
    private String id;
    private String name;
    @Column(name = "api_key_hash", nullable = false, unique = true)
    private String apiKeyHash;
    private String webhookUrl;
    private String settlementAccount;
    private BigDecimal feeRate;
    private String status;
    private Instant createdAt;
    private Instant updatedAt;

    public MerchantDto toDto() {
        return new MerchantDto(id, name, webhookUrl, settlementAccount, feeRate, status);
    }
}
