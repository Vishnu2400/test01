package com.payments.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.kafka.EventJson;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WebhookJobTest {
    @Test
    void jobSurvivesJsonRoundTrip() {
        WebhookJob job = new WebhookJob(UUID.randomUUID(), UUID.randomUUID(), "mer_coffee",
                "http://example/hook", "PAYMENT_CAPTURED", "{\"a\":1}");
        assertThat(EventJson.read(EventJson.write(job), WebhookJob.class)).isEqualTo(job);
    }
}
