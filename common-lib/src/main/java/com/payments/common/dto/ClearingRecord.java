package com.payments.common.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** One line sent by Settlement to the card network for clearing. type is SALE or REFUND. */
public record ClearingRecord(UUID paymentId, String merchantId, String type, BigDecimal amount, String currency) {
}
