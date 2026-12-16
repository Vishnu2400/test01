package com.payments.payment;

import com.payments.common.dto.AuthorizationRequest;
import com.payments.common.dto.AuthorizationResponse;
import com.payments.common.http.RestClients;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryRegistry;
import java.time.Duration;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Calls the Authorization Service with a read timeout, retry and circuit breaker.
 * Retrying is safe because authorization is idempotent on paymentId.
 */
@Component
@Slf4j
public class AuthorizationClient {
    private final RestClient client;
    private final Retry retry;
    private final CircuitBreaker breaker;

    public AuthorizationClient(RestClient.Builder builder, RetryRegistry retries, CircuitBreakerRegistry breakers,
                               @Value("${payments.authorization.url}") String url,
                               @Value("${payments.authorization.read-timeout:5s}") Duration readTimeout) {
        this.client = RestClients.create(builder, url, Duration.ofSeconds(1), readTimeout);
        this.retry = retries.retry("authorization");
        this.breaker = breakers.circuitBreaker("authorization");
        retry.getEventPublisher().onRetry(e -> log.warn("Retrying authorization call (attempt {}): {}",
                e.getNumberOfRetryAttempts(), e.getLastThrowable() == null ? "" : e.getLastThrowable().toString()));
    }

    public AuthorizationResponse authorize(AuthorizationRequest req) {
        Supplier<AuthorizationResponse> call = () -> client.post().uri("/authorize").body(req)
                .retrieve().body(AuthorizationResponse.class);
        return Retry.decorateSupplier(retry, CircuitBreaker.decorateSupplier(breaker, call)).get();
    }
}
