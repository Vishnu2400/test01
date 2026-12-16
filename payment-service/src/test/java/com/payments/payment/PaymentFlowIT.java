package com.payments.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.payments.common.dto.AuthorizationRequest;
import com.payments.common.dto.AuthorizationResponse;
import com.payments.common.flags.FeatureFlags;
import com.payments.common.web.ApiException;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

@SpringBootTest(properties = "payments.outbox.poll-interval=PT0.1S")
@Testcontainers
class PaymentFlowIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:3.9.1");

    @MockitoBean
    AuthorizationClient authClient;

    @Autowired
    PaymentService service;
    @Autowired
    FeatureFlags flags;
    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void approveEverything() {
        when(authClient.authorize(any())).thenAnswer(inv -> {
            AuthorizationRequest r = inv.getArgument(0);
            return new AuthorizationResponse(UUID.randomUUID(), r.paymentId(), true, "00", "Approved", "123456",
                    0, "ALLOW", null);
        });
    }

    private PaymentDtos.CreatePaymentRequest request(String amount, boolean capture) {
        return new PaymentDtos.CreatePaymentRequest(new BigDecimal(amount), "USD", "tok_4111111111111111", 12, 2030,
                "US", capture, "test");
    }

    @Test
    void sameIdempotencyKeyReturnsSamePaymentAndAuthorizesOnce() {
        String key = "key-" + UUID.randomUUID();
        var first = service.create("mer_coffee", key, request("10.00", false));
        var second = service.create("mer_coffee", key, request("10.00", false));

        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(second.response().id()).isEqualTo(first.response().id());
        verify(authClient, times(1)).authorize(any());
    }

    @Test
    void sameKeyWithDifferentBodyIsRejected() {
        String key = "key-" + UUID.randomUUID();
        service.create("mer_coffee", key, request("10.00", false));
        assertThatThrownBy(() -> service.create("mer_coffee", key, request("99.00", false)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("different request body");
    }

    @Test
    void idempotencyBugFlagCreatesDuplicatePayments() {
        String key = "key-" + UUID.randomUUID();
        flags.set(IdempotencyService.FLAG_DISABLED, true);
        try {
            var first = service.create("mer_coffee", key, request("10.00", false));
            var second = service.create("mer_coffee", key, request("10.00", false));
            assertThat(second.response().id()).isNotEqualTo(first.response().id());
        } finally {
            flags.set(IdempotencyService.FLAG_DISABLED, false);
        }
    }

    @Test
    void capturedPaymentIsPublishedThroughTheOutbox() throws Exception {
        var result = service.create("mer_coffee", "key-" + UUID.randomUUID(), request("25.00", true));
        assertThat(result.response().status()).isEqualTo("CAPTURED");

        UUID id = result.response().id();
        long deadline = System.currentTimeMillis() + 15000;
        Integer unpublished = null;
        while (System.currentTimeMillis() < deadline) {
            unpublished = jdbc.queryForObject(
                    "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND published_at IS NULL", Integer.class, id);
            if (unpublished == 0) {
                break;
            }
            Thread.sleep(200);
        }
        assertThat(unpublished).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM outbox WHERE aggregate_id = ?", Integer.class, id))
                .isEqualTo(2); // AUTHORIZED and CAPTURED
    }

    @Test
    void cannotRefundAnAuthorizedPaymentThatWasNotCaptured() {
        var result = service.create("mer_coffee", "key-" + UUID.randomUUID(), request("5.00", false));
        assertThatThrownBy(() -> service.refund(result.response().id(), "mer_coffee", null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("cannot move from AUTHORIZED to REFUNDED");
    }
}
