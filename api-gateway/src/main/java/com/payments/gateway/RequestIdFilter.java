package com.payments.gateway;

import com.payments.common.Headers;
import com.payments.common.logging.TraceIds;
import java.util.UUID;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/** Makes sure every call has an X-Request-Id, and returns request and trace IDs to the caller. */
@Component
public class RequestIdFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String requestId = exchange.getRequest().getHeaders().getFirst(Headers.REQUEST_ID);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        String id = requestId;
        ServerWebExchange mutated = exchange.mutate()
                .request(r -> r.headers(h -> h.set(Headers.REQUEST_ID, id)))
                .build();
        String traceId = TraceIds.current();
        // Set just before the response is sent, replacing any copy echoed by the downstream service.
        mutated.getResponse().beforeCommit(() -> {
            mutated.getResponse().getHeaders().set(Headers.REQUEST_ID, id);
            if (traceId != null) {
                mutated.getResponse().getHeaders().set(Headers.TRACE_ID, traceId);
            }
            return Mono.empty();
        });
        return chain.filter(mutated);
    }

    @Override
    public int getOrder() {
        return -200;
    }
}
