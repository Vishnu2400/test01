package com.payments.authorization;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Authorization metrics: auth_decisions_total, auth_latency_seconds, issuer_requests_total,
 * issuer_errors_total, auth_approval_rate (last 60 seconds) and auth_open_holds.
 */
@Component
public class AuthMetrics {
    private static final int WINDOW_SECONDS = 60;

    private final MeterRegistry registry;
    private final AuthHoldRepository holds;
    private final long[] approvedBuckets = new long[WINDOW_SECONDS];
    private final long[] totalBuckets = new long[WINDOW_SECONDS];
    private final long[] bucketSecond = new long[WINDOW_SECONDS];
    private final AtomicLong openHolds = new AtomicLong();

    public AuthMetrics(MeterRegistry registry, AuthHoldRepository holds) {
        this.registry = registry;
        this.holds = holds;
        Gauge.builder("auth_approval_rate", this, AuthMetrics::approvalRate)
                .description("Share of authorizations approved in the last 60 seconds (0..1)")
                .register(registry);
        Gauge.builder("auth_open_holds", openHolds, AtomicLong::get)
                .description("Authorization holds that are still open (PENDING or ACTIVE)")
                .register(registry);
    }

    public void recordDecision(boolean approved, String responseCode, Duration latency) {
        String outcome = approved ? "approved" : "declined";
        Counter.builder("auth_decisions_total").tag("outcome", outcome).tag("response_code", responseCode)
                .register(registry).increment();
        Timer.builder("auth_latency_seconds").tag("outcome", outcome)
                .publishPercentileHistogram()
                .description("End to end authorization latency")
                .register(registry).record(latency);
        addToWindow(approved);
    }

    public void issuerCall(boolean ok) {
        Counter.builder("issuer_requests_total").tag("outcome", ok ? "ok" : "error").register(registry).increment();
    }

    public void issuerError(String reason) {
        Counter.builder("issuer_errors_total").tag("reason", reason).register(registry).increment();
    }

    private synchronized void addToWindow(boolean approved) {
        long now = System.currentTimeMillis() / 1000;
        int i = (int) (now % WINDOW_SECONDS);
        if (bucketSecond[i] != now) {
            bucketSecond[i] = now;
            approvedBuckets[i] = 0;
            totalBuckets[i] = 0;
        }
        totalBuckets[i]++;
        if (approved) {
            approvedBuckets[i]++;
        }
    }

    synchronized double approvalRate() {
        long now = System.currentTimeMillis() / 1000;
        long approved = 0;
        long total = 0;
        for (int i = 0; i < WINDOW_SECONDS; i++) {
            if (now - bucketSecond[i] < WINDOW_SECONDS) {
                approved += approvedBuckets[i];
                total += totalBuckets[i];
            }
        }
        return total == 0 ? Double.NaN : (double) approved / total;
    }

    @Scheduled(fixedDelay = 15000)
    void refreshOpenHolds() {
        try {
            openHolds.set(holds.countOpen());
        } catch (Exception ignored) {
            // DB may be unavailable during an incident; keep the last value
        }
    }
}
