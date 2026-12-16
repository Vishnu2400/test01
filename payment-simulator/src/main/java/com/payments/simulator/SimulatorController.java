package com.payments.simulator;

import com.payments.common.http.RestClients;
import com.payments.common.web.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;

@RestController
@RequestMapping("/sim")
public class SimulatorController {
    private final TrafficGenerator traffic;
    private final ScenarioService scenarios;
    private final RestClient settlement;

    public SimulatorController(TrafficGenerator traffic, ScenarioService scenarios, RestClient.Builder builder,
                               SimulatorProperties props) {
        this.traffic = traffic;
        this.scenarios = scenarios;
        this.settlement = RestClients.create(builder, props.services().get("settlement-service"),
                Duration.ofSeconds(2), Duration.ofSeconds(120));
    }

    @Operation(summary = "Start sending payments at the given rate (transactions per second)")
    @PostMapping("/start")
    public Map<String, Object> start(@RequestParam(defaultValue = "20") int tps) {
        traffic.start(tps);
        return traffic.status();
    }

    @PostMapping("/stop")
    public Map<String, Object> stop() {
        traffic.stop();
        return traffic.status();
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return traffic.status();
    }

    @Operation(summary = "List scenarios and whether each is on")
    @GetMapping("/scenarios")
    public List<Map<String, Object>> list() {
        return scenarios.list();
    }

    @Operation(summary = "Turn a failure scenario on or off. Use name 'reset' to turn everything off.")
    @PostMapping("/scenario/{name}")
    public Map<String, Object> scenario(@PathVariable String name, @RequestParam(defaultValue = "true") boolean enabled) {
        if ("reset".equals(name)) {
            return scenarios.resetAll();
        }
        Scenario s = Scenario.byId(name).orElseThrow(() -> ApiException.badRequest("UNKNOWN_SCENARIO",
                "Unknown scenario " + name + ". GET /sim/scenarios lists them."));
        return scenarios.set(s, enabled);
    }

    @Operation(summary = "Run a settlement batch now (instead of waiting for the 5 minute schedule)")
    @PostMapping("/settle-now")
    public Map<?, ?> settleNow() {
        return settlement.post().uri("/settlements/run").retrieve().body(Map.class);
    }
}
