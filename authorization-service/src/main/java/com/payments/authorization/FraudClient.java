package com.payments.authorization;

import com.payments.common.dto.FraudCheckRequest;
import com.payments.common.dto.FraudCheckResponse;
import com.payments.common.dto.FraudDecision;
import com.payments.common.http.RestClients;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Calls the Fraud Service. If fraud is unavailable we fail open (ALLOW) and say so in the reasons. */
@Component
@Slf4j
public class FraudClient {
    private final RestClient client;
    private final CircuitBreaker breaker;

    public FraudClient(RestClient.Builder builder, CircuitBreakerRegistry registry,
                       @Value("${payments.fraud.url}") String url,
                       @Value("${payments.fraud.read-timeout:1s}") Duration readTimeout) {
        this.client = RestClients.create(builder, url, Duration.ofMillis(500), readTimeout);
        this.breaker = registry.circuitBreaker("fraud");
    }

    public FraudCheckResponse check(FraudCheckRequest req) {
        try {
            return breaker.executeSupplier(() -> client.post().uri("/fraud/check").body(req)
                    .retrieve().body(FraudCheckResponse.class));
        } catch (Exception e) {
            log.warn("Fraud service unavailable, failing open: {}", e.toString());
            return new FraudCheckResponse(req.paymentId(), 0, FraudDecision.ALLOW, List.of("FRAUD_UNAVAILABLE"));
        }
    }
}
