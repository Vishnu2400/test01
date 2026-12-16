package com.payments.common.dto;

import java.util.List;
import java.util.UUID;

/** A list of payment IDs, used by internal "check these" endpoints. */
public record PaymentIdsRequest(List<UUID> paymentIds) {
}
