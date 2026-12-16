package com.payments.simulator;

import com.payments.common.flags.FeatureFlags;
import com.payments.common.http.RestClients;
import java.time.Duration;
import java.util.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/** Turns scenarios on and off by calling each service's /admin/flags endpoint. */
@Service
@Slf4j
public class ScenarioService {
    private final Map<String, RestClient> clients = new HashMap<>();
    private final FeatureFlags localFlags;
    private final TrafficGenerator traffic;
    private final SimulatorProperties props;

    public ScenarioService(RestClient.Builder builder, SimulatorProperties props, FeatureFlags localFlags,
                           TrafficGenerator traffic) {
        this.localFlags = localFlags;
        this.traffic = traffic;
        this.props = props;
        props.services().forEach((name, url) ->
                clients.put(name, RestClients.create(builder, url, Duration.ofSeconds(2), Duration.ofSeconds(5))));
    }

    public Map<String, Object> set(Scenario scenario, boolean enabled) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Scenario.Target t : scenario.targets()) {
            result.put(t.service() + ":" + t.flag(), setFlag(t, enabled));
        }
        if (scenario == Scenario.LEDGER_CONSUMER_CRASH && enabled) {
            // Also drop a few unparseable messages on the topic, like a bad deploy upstream would.
            clients.get("payment-service").post().uri("/admin/kafka/poison?count=3").retrieve().toBodilessEntity();
            result.put("poisonMessages", 3);
        }
        if (scenario == Scenario.DUPLICATE_PAYMENTS) {
            // Make merchant retries common so the missing idempotency check shows quickly.
            traffic.setRetryRate(enabled ? 0.30 : props.retryRate());
            result.put("retryRate", enabled ? 0.30 : props.retryRate());
        }
        log.warn("Scenario {} switched {}", scenario.id(), enabled ? "ON" : "OFF");
        return result;
    }

    public Map<String, Object> resetAll() {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Scenario s : Scenario.values()) {
            result.put(s.id(), set(s, false));
        }
        return result;
    }

    public List<Map<String, Object>> list() {
        Map<String, Map<String, Boolean>> current = new HashMap<>();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Scenario s : Scenario.values()) {
            boolean on = s.targets().stream().allMatch(t -> current
                    .computeIfAbsent(t.service(), this::readFlags).getOrDefault(t.flag(), false));
            out.add(Map.of("name", s.id(), "description", s.description(), "enabled", on,
                    "flags", s.targets().stream().map(t -> t.service() + ":" + t.flag()).toList()));
        }
        return out;
    }

    private Object setFlag(Scenario.Target t, boolean enabled) {
        if ("payment-simulator".equals(t.service())) {
            localFlags.set(t.flag(), enabled);
            return "ok";
        }
        try {
            clients.get(t.service()).post().uri("/admin/flags/{flag}?enabled={on}", t.flag(), enabled)
                    .retrieve().toBodilessEntity();
            return "ok";
        } catch (Exception e) {
            log.error("Could not set {} on {}: {}", t.flag(), t.service(), e.toString());
            return "error: " + e.getMessage();
        }
    }

    private Map<String, Boolean> readFlags(String service) {
        if ("payment-simulator".equals(service)) {
            return localFlags.all();
        }
        try {
            return clients.get(service).get().uri("/admin/flags").retrieve().body(new ParameterizedTypeReference<>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }
}
