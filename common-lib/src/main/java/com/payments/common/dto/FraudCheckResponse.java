package com.payments.common.dto;

import java.util.List;
import java.util.UUID;

public record FraudCheckResponse(UUID paymentId, int riskScore, FraudDecision decision, List<String> reasons) {
}
