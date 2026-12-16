package com.payments.common.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.UUID;

public record AuthorizationRequest(
        @NotNull UUID paymentId,
        @NotBlank String merchantId,
        @NotBlank String cardToken,
        @Min(1) @Max(12) int expiryMonth,
        @Min(2000) int expiryYear,
        @NotNull @Positive BigDecimal amount,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @Size(min = 2, max = 2) String country) {
}
