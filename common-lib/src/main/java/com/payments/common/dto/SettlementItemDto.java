package com.payments.common.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** One line of our own settlement batch, as served by the Settlement Service. */
public record SettlementItemDto(UUID batchId, UUID paymentId, String merchantId, String type, BigDecimal amount,
                                BigDecimal fee, String currency, String idempotencyKey) {
}
