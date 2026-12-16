package com.payments.common.dto;

import java.math.BigDecimal;

public record MerchantDto(String id, String name, String webhookUrl, String settlementAccount, BigDecimal feeRate, String status) {
}
