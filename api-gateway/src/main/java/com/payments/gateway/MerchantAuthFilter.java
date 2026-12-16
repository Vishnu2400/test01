package com.payments.gateway;

import com.payments.common.Headers;
import com.payments.common.dto.MerchantDto;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Authentication at the edge:
 * - /payments and /refunds need a merchant X-API-Key. The gateway looks it up in the Merchant
 *   Service (cached for 60 s) and forwards X-Merchant-Id. Any X-Merchant-Id sent by the caller is dropped.
 * - /merchants needs the X-Admin-Key.
 */
@Component
@Slf4j
public class MerchantAuthFilter implements GlobalFilter, Ordered {
    private static final Duration CACHE_TTL = Duration.ofSeconds(60);

    private final WebClient merchantClient;
    private final String adminKey;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    record Cached(MerchantDto merchant, Instant expiresAt) {
    }

    public MerchantAuthFilter(WebClient.Builder builder,
                              @Value("${payments.gateway.merchant-service-url}") String merchantUrl,
                              @Value("${payments.gateway.admin-key}") String adminKey) {
        this.merchantClient = builder.baseUrl(merchantUrl).build();
        this.adminKey = adminKey;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        if (path.startsWith("/merchants")) {
            if (!adminKey.equals(exchange.getRequest().getHeaders().getFirst(Headers.ADMIN_KEY))) {
                return reject(exchange, HttpStatus.UNAUTHORIZED, "ADMIN_KEY_REQUIRED", "Send a valid X-Admin-Key header");
            }
            return chain.filter(exchange);
        }
        if (!path.startsWith("/payments") && !path.startsWith("/refunds")) {
            return chain.filter(exchange);
        }
        String apiKey = exchange.getRequest().getHeaders().getFirst(Headers.API_KEY);
        if (apiKey == null || apiKey.isBlank()) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "API_KEY_REQUIRED", "Send your X-API-Key header");
        }
        return lookup(apiKey)
                .flatMap(merchant -> chain.filter(exchange.mutate()
                        .request(r -> r.headers(h -> {
                            h.remove(Headers.API_KEY);
                            h.set(Headers.MERCHANT_ID, merchant.id());
                        }))
                        .build()))
                .onErrorResume(InvalidKey.class,
                        e -> reject(exchange, HttpStatus.UNAUTHORIZED, "INVALID_API_KEY", "Unknown or inactive API key"))
                .onErrorResume(MerchantServiceDown.class,
                        e -> reject(exchange, HttpStatus.SERVICE_UNAVAILABLE, "AUTH_UNAVAILABLE", "Cannot verify API key right now"));
    }

    private Mono<MerchantDto> lookup(String apiKey) {
        Cached c = cache.get(apiKey);
        if (c != null && c.expiresAt().isAfter(Instant.now())) {
            return Mono.just(c.merchant());
        }
        return merchantClient.get().uri("/internal/merchants/auth")
                .header(Headers.API_KEY, apiKey)
                .retrieve()
                .bodyToMono(MerchantDto.class)
                .timeout(Duration.ofSeconds(2))
                .doOnNext(m -> cache.put(apiKey, new Cached(m, Instant.now().plus(CACHE_TTL))))
                .onErrorMap(WebClientResponseException.Unauthorized.class, e -> new InvalidKey())
                .onErrorMap(e -> !(e instanceof InvalidKey), e -> {
                    log.error("Merchant service lookup failed: {}", e.toString());
                    return new MerchantServiceDown();
                });
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String code, String message) {
        var response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"status\":" + status.value() + ",\"code\":\"" + code + "\",\"message\":\"" + message + "\"}";
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }

    static class InvalidKey extends RuntimeException {
    }

    static class MerchantServiceDown extends RuntimeException {
    }
}
