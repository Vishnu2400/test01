package com.payments.notification;

import com.payments.common.Topics;
import com.payments.common.http.RestClients;
import com.payments.common.kafka.DlqMetrics;
import com.payments.common.kafka.EventJson;
import com.payments.common.logging.LogContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Delivers webhooks. A failed delivery goes to a retry topic and is tried again after 2 s, 4 s and
 * 8 s (non-blocking: other webhooks keep flowing). After the last try it lands on notifications.dlq.
 */
@Component
@Slf4j
public class WebhookSender {
    private final RestClient http;
    private final JdbcTemplate jdbc;
    private final MeterRegistry registry;
    private final DlqMetrics dlqMetrics;

    public WebhookSender(RestClient.Builder builder, JdbcTemplate jdbc, MeterRegistry registry, DlqMetrics dlqMetrics) {
        this.http = RestClients.create(builder, "", Duration.ofSeconds(1), Duration.ofSeconds(2));
        this.jdbc = jdbc;
        this.registry = registry;
        this.dlqMetrics = dlqMetrics;
    }

    @RetryableTopic(
            attempts = "4",
            backoff = @Backoff(delay = 2000, multiplier = 2.0),
            retryTopicSuffix = "-retry",
            dltTopicSuffix = Topics.DLQ_SUFFIX,
            topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
            numPartitions = "3",
            replicationFactor = "1")
    @KafkaListener(topics = Topics.NOTIFICATIONS, groupId = "notification-service")
    public void deliver(String message, @Header(name = KafkaHeaders.RECEIVED_TOPIC) String topic) {
        WebhookJob job = EventJson.read(message, WebhookJob.class);
        try (var ctx = LogContext.of(job.paymentId(), job.merchantId())) {
            jdbc.update("UPDATE webhook_deliveries SET attempts = attempts + 1, updated_at = now() WHERE id = ?",
                    job.deliveryId());
            try {
                http.post().uri(job.url())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Webhook-Id", job.deliveryId().toString())
                        .header("X-Webhook-Event", job.eventType())
                        .body(job.payload())
                        .retrieve()
                        .toBodilessEntity();
            } catch (Exception e) {
                count("failed_attempt");
                jdbc.update("UPDATE webhook_deliveries SET status = 'RETRYING', last_error = ? WHERE id = ?",
                        truncate(e.toString()), job.deliveryId());
                log.warn("Webhook {} to {} failed on {}: {}", job.eventType(), job.url(), topic, e.getMessage());
                throw e;
            }
            jdbc.update("UPDATE webhook_deliveries SET status = 'DELIVERED', last_error = NULL, updated_at = now() WHERE id = ?",
                    job.deliveryId());
            count("delivered");
            log.debug("Webhook {} delivered", job.eventType());
        }
    }

    @DltHandler
    public void deadLetter(String message) {
        WebhookJob job = EventJson.read(message, WebhookJob.class);
        try (var ctx = LogContext.of(job.paymentId(), job.merchantId())) {
            jdbc.update("UPDATE webhook_deliveries SET status = 'DEAD_LETTERED', updated_at = now() WHERE id = ?",
                    job.deliveryId());
            count("dead_lettered");
            dlqMetrics.increment(Topics.dlq(Topics.NOTIFICATIONS));
            log.error("Webhook {} to {} gave up after all retries, moved to {}", job.eventType(), job.url(),
                    Topics.dlq(Topics.NOTIFICATIONS));
        }
    }

    private void count(String outcome) {
        Counter.builder("webhook_deliveries_total").tag("outcome", outcome).register(registry).increment();
    }

    private static String truncate(String s) {
        return s.length() > 300 ? s.substring(0, 300) : s;
    }
}
