package com.payments.fraud;

import com.payments.common.CardTokens;
import com.payments.common.dto.FraudCheckRequest;
import com.payments.common.dto.FraudCheckResponse;
import com.payments.common.logging.LogContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class FraudService {
    private final JdbcTemplate jdbc;
    private final VelocityCounter velocity;
    private final MemoryLeakSimulator leak;
    private final RulesEngine engine;
    private final MeterRegistry registry;

    public FraudService(JdbcTemplate jdbc, VelocityCounter velocity, MemoryLeakSimulator leak,
                        FraudProperties props, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.velocity = velocity;
        this.leak = leak;
        this.engine = new RulesEngine(props);
        this.registry = registry;
    }

    public FraudCheckResponse check(FraudCheckRequest req) {
        try (var ctx = LogContext.of(req.paymentId(), req.merchantId())) {
            leak.maybeLeak();
            long count = velocity.incrementAndGet(req.cardToken());
            boolean blockedCountry = req.country() != null && exists(
                    "SELECT count(*) FROM blocked_countries WHERE country_code = ?", req.country().toUpperCase());
            boolean blockedCard = exists("SELECT count(*) FROM blocked_cards WHERE card_token = ?", req.cardToken());

            FraudCheckResponse result = engine.evaluate(req, new RulesEngine.Facts(count, blockedCountry, blockedCard));

            jdbc.update("""
                    INSERT INTO fraud_checks (payment_id, merchant_id, card_token_masked, amount, currency, country,
                                              risk_score, decision, reasons)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    req.paymentId(), req.merchantId(), CardTokens.mask(req.cardToken()), req.amount(), req.currency(),
                    req.country(), result.riskScore(), result.decision().name(), String.join(",", result.reasons()));

            Counter.builder("fraud_decisions_total").tag("decision", result.decision().name())
                    .register(registry).increment();
            log.info("Fraud check score={} decision={} reasons={}", result.riskScore(), result.decision(), result.reasons());
            return result;
        }
    }

    private boolean exists(String sql, String value) {
        Integer n = jdbc.queryForObject(sql, Integer.class, value);
        return n != null && n > 0;
    }

    public List<String> blockedCountries() {
        return jdbc.queryForList("SELECT country_code FROM blocked_countries ORDER BY 1", String.class);
    }

    public void blockCard(String token, String reason) {
        jdbc.update("INSERT INTO blocked_cards (card_token, reason) VALUES (?, ?) ON CONFLICT DO NOTHING", token, reason);
        log.warn("Card {} added to block list: {}", CardTokens.mask(token), reason);
    }
}
