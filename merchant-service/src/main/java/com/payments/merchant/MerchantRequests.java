package com.payments.merchant;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

final class MerchantRequests {
    private MerchantRequests() {
    }

    record Create(@NotBlank String name,
                  @NotBlank String webhookUrl,
                  @NotBlank String settlementAccount,
                  @NotNull @DecimalMin("0.0") @DecimalMax("0.2") BigDecimal feeRate) {
    }

    record Update(String webhookUrl,
                  @DecimalMin("0.0") @DecimalMax("0.2") BigDecimal feeRate,
                  @Pattern(regexp = "ACTIVE|SUSPENDED") String status) {
    }

    /** Returned only at creation: the one time the plain API key is visible. */
    record Created(String id, String name, String apiKey, String webhookUrl, String settlementAccount,
                   BigDecimal feeRate, String status) {
    }
}
