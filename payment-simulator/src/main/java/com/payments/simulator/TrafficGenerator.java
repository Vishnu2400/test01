package com.payments.simulator;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Sends payments at a steady rate. Each payment follows a realistic life:
 * - 80% of approvals are captured in the same call (capture=true),
 * - 15% are authorized first and captured 1-3 seconds later,
 * - 5% are never captured (the hold expires later),
 * - some requests are retried with the same Idempotency-Key,
 * - some captured payments are refunded a few seconds later.
 */
@Component
@Slf4j
public class TrafficGenerator {
    private final GatewayClient gateway;
    private final SimulatorProperties props;
    private final MeterRegistry registry;
    private final ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor();
    private final ScheduledExecutorService delayed = Executors.newScheduledThreadPool(2);
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore inFlight;
    private final Map<String, AtomicLong> outcomes = new ConcurrentHashMap<>();
    private volatile ScheduledFuture<?> task;
    private volatile int tps;
    private volatile double retryRate;

    public TrafficGenerator(GatewayClient gateway, SimulatorProperties props, MeterRegistry registry) {
        this.gateway = gateway;
        this.props = props;
        this.registry = registry;
        this.inFlight = new Semaphore(props.maxInFlight());
        this.retryRate = props.retryRate();
        Gauge.builder("sim_in_flight", inFlight, s -> props.maxInFlight() - s.availablePermits()).register(registry);
        Gauge.builder("sim_target_tps", this, g -> g.tps).register(registry);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void autostart() {
        if (props.autostartTps() > 0) {
            log.info("Autostarting traffic at {} TPS", props.autostartTps());
            start(props.autostartTps());
        }
    }

    public synchronized void start(int tps) {
        stop();
        this.tps = Math.max(1, Math.min(tps, 500));
        long periodMicros = 1_000_000L / this.tps;
        task = ticker.scheduleAtFixedRate(this::tick, 0, periodMicros, TimeUnit.MICROSECONDS);
        log.info("Traffic started at {} TPS", this.tps);
    }

    public synchronized void stop() {
        if (task != null) {
            task.cancel(false);
            task = null;
            log.info("Traffic stopped");
        }
        tps = 0;
    }

    public void setRetryRate(double rate) {
        this.retryRate = rate;
    }

    public Map<String, Object> status() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("running", task != null);
        s.put("tps", tps);
        s.put("inFlight", props.maxInFlight() - inFlight.availablePermits());
        s.put("retryRate", retryRate);
        Map<String, Long> counts = new TreeMap<>();
        outcomes.forEach((k, v) -> counts.put(k, v.get()));
        s.put("outcomes", counts);
        return s;
    }

    private void tick() {
        if (!inFlight.tryAcquire()) {
            count("dropped_backpressure");
            return;
        }
        workers.submit(() -> {
            try {
                onePayment();
            } catch (Exception e) {
                log.warn("Simulated payment failed: {}", e.toString());
            } finally {
                inFlight.release();
            }
        });
    }

    private void onePayment() {
        SimulatorProperties.MerchantProfile m = pickMerchant();
        TrafficMix.Planned plan = TrafficMix.plan(m);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double captureStyle = rnd.nextDouble();
        boolean captureNow = captureStyle < 0.80;
        plan.body().put("capture", captureNow);
        String key = "sim-" + UUID.randomUUID();

        GatewayClient.Response r = gateway.createPayment(m.apiKey(), key, plan.body());
        record(plan, r);

        if (rnd.nextDouble() < retryRate) {
            // The merchant did not see our answer (timeout) and retries with the same key.
            GatewayClient.Response retry = gateway.createPayment(m.apiKey(), key, plan.body());
            count("retry_same_key_http_" + retry.status());
        }

        if (r.status() == 201 && "AUTHORIZED".equals(r.paymentStatus()) && captureStyle < 0.95) {
            String id = r.id();
            delayed.schedule(() -> workers.submit(() -> count("capture_later_http_" + gateway.capture(m.apiKey(), id).status())),
                    1000 + rnd.nextInt(2000), TimeUnit.MILLISECONDS);
        }
        if (r.status() == 201 && "CAPTURED".equals(r.paymentStatus()) && rnd.nextDouble() < props.refundRate()) {
            String id = r.id();
            delayed.schedule(() -> workers.submit(() -> count("refund_http_" + gateway.refund(m.apiKey(), id).status())),
                    3000 + rnd.nextInt(5000), TimeUnit.MILLISECONDS);
        }
    }

    private void record(TrafficMix.Planned plan, GatewayClient.Response r) {
        String outcome = r.paymentStatus() != null ? r.paymentStatus() : "HTTP_" + r.status();
        count("payment_" + outcome);
        Counter.builder("sim_payments_total").tag("planned", plan.kind().name()).tag("label", plan.label())
                .tag("outcome", outcome).register(registry).increment();
    }

    private void count(String key) {
        outcomes.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
    }

    private SimulatorProperties.MerchantProfile pickMerchant() {
        double total = props.merchants().stream().mapToDouble(SimulatorProperties.MerchantProfile::weight).sum();
        double r = ThreadLocalRandom.current().nextDouble() * total;
        for (SimulatorProperties.MerchantProfile m : props.merchants()) {
            r -= m.weight();
            if (r <= 0) {
                return m;
            }
        }
        return props.merchants().getLast();
    }

    @PreDestroy
    void shutdown() {
        ticker.shutdownNow();
        delayed.shutdownNow();
        workers.shutdownNow();
    }
}
