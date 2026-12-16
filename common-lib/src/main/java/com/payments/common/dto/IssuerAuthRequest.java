package com.payments.common.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

public record IssuerAuthRequest(
        @NotNull UUID paymentId,
        @NotBlank String merchantId,
        @NotBlank String cardToken,
        int expiryMonth,
        int expiryYear,
        @NotNull BigDecimal amount,
        @NotBlank String currency) {
}
