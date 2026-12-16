package com.payments.common.dto;

import java.util.List;
import java.util.UUID;

public record ClearingRequest(UUID batchId, List<ClearingRecord> records) {
}
