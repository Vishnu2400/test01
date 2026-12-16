package com.payments.common.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** One line of the bank's (mock issuer's) settlement file. */
public record BankSettlementRecord(UUID batchId, UUID paymentId, String merchantId, String type, BigDecimal amount,
                                   String currency, String issuerAuthCode) {
}
