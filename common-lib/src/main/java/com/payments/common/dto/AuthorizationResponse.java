package com.payments.common.dto;

import java.time.Instant;
import java.util.UUID;

public record AuthorizationResponse(
        UUID authorizationId,
        UUID paymentId,
        boolean approved,
        String responseCode,
        String responseMessage,
        String authCode,
        Integer riskScore,
        String fraudDecision,
        Instant holdExpiresAt) {
}
