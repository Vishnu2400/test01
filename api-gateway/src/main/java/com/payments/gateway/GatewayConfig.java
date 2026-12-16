package com.payments.gateway;

import com.payments.common.Headers;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;

@Configuration
public class GatewayConfig {

    /** Rate limits are per merchant. The merchant ID is set by MerchantAuthFilter. */
    @Bean
    public KeyResolver merchantKeyResolver() {
        return exchange -> Mono.justOrEmpty(exchange.getRequest().getHeaders().getFirst(Headers.MERCHANT_ID))
                .defaultIfEmpty("anonymous");
    }
}
