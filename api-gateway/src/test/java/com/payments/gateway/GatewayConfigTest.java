package com.payments.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.Headers;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

class GatewayConfigTest {
    private final GatewayConfig config = new GatewayConfig();

    @Test
    void rateLimitKeyIsTheMerchant() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/payments")
                .header(Headers.MERCHANT_ID, "mer_coffee"));
        assertThat(config.merchantKeyResolver().resolve(exchange).block()).isEqualTo("mer_coffee");
    }

    @Test
    void unauthenticatedCallsShareOneBucket() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/actuator/health"));
        assertThat(config.merchantKeyResolver().resolve(exchange).block()).isEqualTo("anonymous");
    }
}
