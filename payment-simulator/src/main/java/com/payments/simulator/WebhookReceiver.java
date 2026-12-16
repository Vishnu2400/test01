package com.payments.simulator;

import com.payments.common.flags.FeatureFlags;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Pretends to be the merchants' webhook endpoints. With webhook.down on (scenario 9) it answers
 * 503, so the Notification Service retries and finally dead-letters the webhooks.
 */
@RestController
@RequiredArgsConstructor
@Slf4j
public class WebhookReceiver {
    public static final String FLAG = "webhook.down";

    private final FeatureFlags flags;
    private final MeterRegistry registry;

    @PostMapping("/webhooks/{merchantId}")
    public ResponseEntity<Void> receive(@PathVariable String merchantId,
                                        @RequestHeader(value = "X-Webhook-Event", required = false) String event,
                                        @RequestBody(required = false) String body) {
        if (flags.isOn(FLAG)) {
            Counter.builder("sim_webhooks_received_total").tag("merchant", merchantId).tag("result", "rejected_503")
                    .register(registry).increment();
            return ResponseEntity.status(503).build();
        }
        Counter.builder("sim_webhooks_received_total").tag("merchant", merchantId).tag("result", "accepted")
                .register(registry).increment();
        log.debug("Webhook {} received for {}", event, merchantId);
        return ResponseEntity.ok().build();
    }
}
