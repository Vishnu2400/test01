package com.payments.authorization;

import com.payments.common.dto.IssuerAuthRequest;
import com.payments.common.dto.IssuerAuthResponse;
import com.payments.common.http.RestClients;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

/** Calls the card issuer through a circuit breaker. Errors are classified for metrics. */
@Component
public class IssuerClient {
    private final RestClient client;
    private final CircuitBreaker breaker;

    public IssuerClient(RestClient.Builder builder, CircuitBreakerRegistry registry,
                        @Value("${payments.issuer.url}") String url,
                        @Value("${payments.issuer.read-timeout:2s}") Duration readTimeout) {
        this.client = RestClients.create(builder, url, Duration.ofMillis(500), readTimeout);
        this.breaker = registry.circuitBreaker("issuer");
    }

    public IssuerAuthResponse authorize(IssuerAuthRequest req) {
        return breaker.executeSupplier(() -> client.post().uri("/issuer/authorize").body(req)
                .retrieve().body(IssuerAuthResponse.class));
    }

    /** Short label used in the issuer_errors_total{reason} metric and logs. */
    public static String errorReason(Throwable e) {
        if (e instanceof CallNotPermittedException) {
            return "circuit_open";
        }
        if (e instanceof HttpServerErrorException) {
            return "server_error";
        }
        if (e instanceof ResourceAccessException) {
            Throwable c = e.getCause();
            if (c instanceof HttpTimeoutException || c instanceof SocketTimeoutException) {
                return "timeout";
            }
            return "connection";
        }
        return "other";
    }
}
