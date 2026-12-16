package com.payments.common.logging;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;

/** Reads the current OpenTelemetry trace ID (set by the OTel Java agent). */
public final class TraceIds {
    private TraceIds() {
    }

    public static String current() {
        SpanContext ctx = Span.current().getSpanContext();
        return ctx.isValid() ? ctx.getTraceId() : null;
    }
}
