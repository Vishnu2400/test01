package com.payments.common.dto;

import java.util.UUID;

public record IssuerAuthResponse(UUID issuerAuthId, UUID paymentId, boolean approved, String responseCode, String authCode) {
}
