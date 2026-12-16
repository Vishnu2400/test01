package com.payments.common.flags;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * In-memory failure flags. The simulator flips these through /admin/flags to inject incidents.
 * Each known flag is also exported as the gauge feature_flag{flag="..."} so Grafana can show which
 * incident is switched on.
 */
public class FeatureFlags {
    private static final Logger log = LoggerFactory.getLogger(FeatureFlags.class);

    private final Map<String, Boolean> flags = new ConcurrentHashMap<>();
    private final List<FlagListener> listeners;
    private final MeterRegistry meterRegistry;

    public FeatureFlags(List<String> knownFlags, List<FlagListener> listeners, MeterRegistry meterRegistry) {
        this.listeners = listeners;
        this.meterRegistry = meterRegistry;
        knownFlags.forEach(this::register);
    }

    private void register(String name) {
        if (flags.putIfAbsent(name, false) == null && meterRegistry != null) {
            Gauge.builder("feature_flag", flags, m -> m.getOrDefault(name, false) ? 1 : 0)
                    .tag("flag", name)
                    .description("1 when a failure flag is switched on")
                    .register(meterRegistry);
        }
    }

    public boolean isOn(String name) {
        return flags.getOrDefault(name, false);
    }

    public void set(String name, boolean enabled) {
        register(name);
        Boolean previous = flags.put(name, enabled);
        if (previous == null || previous != enabled) {
            log.warn("Feature flag {} switched {}", name, enabled ? "ON" : "OFF");
            listeners.forEach(l -> l.onChange(name, enabled));
        }
    }

    public Map<String, Boolean> all() {
        return new TreeMap<>(flags);
    }
}
