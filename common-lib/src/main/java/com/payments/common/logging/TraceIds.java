package com.payments.common.logging;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;

/** Reads and restores OpenTelemetry trace context (the OTel Java agent fills it in at runtime). */
public final class TraceIds {
    private TraceIds() {
    }

    public static String current() {
        SpanContext ctx = Span.current().getSpanContext();
        return ctx.isValid() ? ctx.getTraceId() : null;
    }

    /** The current context as a W3C traceparent string, or null when there is no trace. */
    public static String currentTraceparent() {
        SpanContext c = Span.current().getSpanContext();
        if (!c.isValid()) {
            return null;
        }
        return "00-" + c.getTraceId() + "-" + c.getSpanId() + "-" + c.getTraceFlags().asHex();
    }

    /**
     * Makes a saved traceparent the current parent, so work done later (for example the outbox
     * poller sending to Kafka) joins the original request's trace.
     */
    public static Scope activate(String traceparent) {
        if (traceparent == null) {
            return Scope.noop();
        }
        String[] p = traceparent.split("-");
        if (p.length != 4) {
            return Scope.noop();
        }
        SpanContext remote = SpanContext.createFromRemoteParent(p[1], p[2], TraceFlags.fromHex(p[3], 0),
                TraceState.getDefault());
        if (!remote.isValid()) {
            return Scope.noop();
        }
        return Context.current().with(Span.wrap(remote)).makeCurrent();
    }
}
