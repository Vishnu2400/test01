package com.payments.payment;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {
    }

    public record CreatePaymentRequest(
            @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
            @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
            @NotBlank String cardToken,
            @Min(1) @Max(12) int expiryMonth,
            @Min(2000) @Max(2100) int expiryYear,
            @Pattern(regexp = "[A-Z]{2}") String country,
            boolean capture,
            @Size(max = 200) String description) {
    }

    public record RefundRequest(@Positive @Digits(integer = 15, fraction = 2) BigDecimal amount, String reason) {
    }

    public record PaymentResponse(
            UUID id,
            String merchantId,
            BigDecimal amount,
            String currency,
            String status,
            String responseCode,
            String responseMessage,
            String authCode,
            String cardTokenMasked,
            BigDecimal capturedAmount,
            BigDecimal refundedAmount,
            String idempotencyKey,
            Instant createdAt,
            Instant updatedAt) {

        static PaymentResponse from(Payment p) {
            return new PaymentResponse(p.getId(), p.getMerchantId(), p.getAmount(), p.getCurrency(),
                    p.getStatus().name(), p.getResponseCode(), p.getResponseMessage(), p.getAuthCode(),
                    p.getCardTokenMasked(), p.getCapturedAmount(), p.getRefundedAmount(), p.getIdempotencyKey(),
                    p.getCreatedAt(), p.getUpdatedAt());
        }
    }

    /** A response plus whether it was replayed from an earlier request with the same key. */
    public record Result(PaymentResponse response, boolean replayed) {
    }
}
