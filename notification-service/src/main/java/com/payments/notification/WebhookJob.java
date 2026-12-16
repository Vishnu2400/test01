package com.payments.notification;

import java.util.UUID;

/** Message on the notifications topic: one webhook to deliver. */
public record WebhookJob(UUID deliveryId, UUID paymentId, String merchantId, String url, String eventType, String payload) {
}
