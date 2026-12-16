package com.payments.common.web;

import com.payments.common.Headers;
import com.payments.common.logging.LogContext;
import com.payments.common.logging.TraceIds;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

/** Puts requestId and merchantId into the MDC and echoes request and trace IDs on the response. */
public class RequestContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String requestId = request.getHeader(Headers.REQUEST_ID);
        if (requestId == null || requestId.isBlank()) {
            requestId = UUID.randomUUID().toString();
        }
        String merchantId = request.getHeader(Headers.MERCHANT_ID);
        MDC.put("requestId", requestId);
        if (merchantId != null) {
            MDC.put(LogContext.MERCHANT_ID, merchantId);
        }
        response.setHeader(Headers.REQUEST_ID, requestId);
        String traceId = TraceIds.current();
        if (traceId != null) {
            response.setHeader(Headers.TRACE_ID, traceId);
        }
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove("requestId");
            MDC.remove(LogContext.MERCHANT_ID);
            MDC.remove(LogContext.PAYMENT_ID);
        }
    }
}
