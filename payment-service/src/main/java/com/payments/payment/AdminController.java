package com.payments.payment;

import com.payments.common.Topics;
import io.swagger.v3.oas.annotations.Operation;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.*;

/** Admin helpers for incident practice. Not routed through the gateway. */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
@Slf4j
public class AdminController {
    private final KafkaTemplate<String, String> kafka;

    @Operation(summary = "Publish malformed messages to payment.events (failure scenario 4)")
    @PostMapping("/kafka/poison")
    public Map<String, Object> poison(@RequestParam(defaultValue = "1") int count) {
        for (int i = 0; i < count; i++) {
            kafka.send(Topics.PAYMENT_EVENTS, UUID.randomUUID().toString(), "{\"eventType\":\"PAYMENT_CAPTURED\",\"amount\":\"oops");
        }
        log.warn("Published {} poison messages to {}", count, Topics.PAYMENT_EVENTS);
        return Map.of("published", count, "topic", Topics.PAYMENT_EVENTS);
    }
}
