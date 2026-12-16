package com.payments.common;

/** HTTP header names shared by the gateway and the services. */
public final class Headers {
    public static final String API_KEY = "X-API-Key";
    public static final String ADMIN_KEY = "X-Admin-Key";
    public static final String MERCHANT_ID = "X-Merchant-Id";
    public static final String REQUEST_ID = "X-Request-Id";
    public static final String TRACE_ID = "X-Trace-Id";
    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private Headers() {
    }
}
