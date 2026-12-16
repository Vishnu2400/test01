package com.payments.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
@Testcontainers
class LedgerWriterIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    LedgerWriter writer;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void sameEventIsBookedOnlyOnce() {
        UUID eventId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        assertThat(writer.post(eventId, paymentId, "mer_coffee", "USD", "CAPTURE",
                LedgerRules.capture(new BigDecimal("10.00")))).isTrue();
        assertThat(writer.post(eventId, paymentId, "mer_coffee", "USD", "CAPTURE",
                LedgerRules.capture(new BigDecimal("10.00")))).isFalse();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM ledger_entries WHERE payment_id = ?", Integer.class,
                paymentId)).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END) FROM ledger_entries",
                BigDecimal.class)).isZero();
    }

    @Test
    void entriesCannotBeUpdatedOrDeleted() {
        UUID paymentId = UUID.randomUUID();
        writer.post(UUID.randomUUID(), paymentId, "mer_coffee", "USD", "CAPTURE", LedgerRules.capture(BigDecimal.TEN));

        assertThatThrownBy(() -> jdbc.update("UPDATE ledger_entries SET amount = 1 WHERE payment_id = ?", paymentId))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM ledger_entries WHERE payment_id = ?", paymentId))
                .hasMessageContaining("append-only");
    }
}
