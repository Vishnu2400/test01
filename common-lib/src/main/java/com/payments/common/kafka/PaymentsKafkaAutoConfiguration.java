package com.payments.common.kafka;

import com.payments.common.Topics;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.kafka.common.TopicPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Shared Kafka error handling: retry a failed message a few times, then publish it to
 * "&lt;topic&gt;.dlq". Retry settings come from payments.kafka.retry.*.
 */
@AutoConfiguration(after = KafkaAutoConfiguration.class)
@ConditionalOnClass(KafkaOperations.class)
public class PaymentsKafkaAutoConfiguration {
    private static final Logger log = LoggerFactory.getLogger(PaymentsKafkaAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public DlqMetrics dlqMetrics(MeterRegistry registry) {
        return new DlqMetrics(registry);
    }

    @Bean
    @ConditionalOnBean(KafkaOperations.class)
    @ConditionalOnMissingBean(CommonErrorHandler.class)
    public DefaultErrorHandler paymentsKafkaErrorHandler(
            KafkaOperations<?, ?> kafkaOperations,
            DlqMetrics dlqMetrics,
            @Value("${payments.kafka.retry.interval-ms:500}") long intervalMs,
            @Value("${payments.kafka.retry.max-attempts:2}") long maxAttempts) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaOperations,
                (record, ex) -> {
                    String dlq = Topics.dlq(record.topic());
                    log.error("Sending message from {} offset {} to {}: {}", record.topic(), record.offset(), dlq,
                            ex.getMessage());
                    dlqMetrics.increment(dlq);
                    return new TopicPartition(dlq, -1);
                });
        return new DefaultErrorHandler(recoverer, new FixedBackOff(intervalMs, maxAttempts));
    }
}
