package com.payments.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record FraudCheckRequest(
        @NotNull UUID paymentId,
        @NotBlank String merchantId,
        @NotBlank String cardToken,
        @NotNull BigDecimal amount,
        @NotBlank String currency,
        String country) {
}
