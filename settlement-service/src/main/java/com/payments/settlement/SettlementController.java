package com.payments.settlement;

import com.payments.common.dto.SettlementItemDto;
import com.payments.common.web.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/settlements")
@RequiredArgsConstructor
public class SettlementController {
    private final SettlementJob job;
    private final JdbcTemplate jdbc;

    @Operation(summary = "Run a settlement batch now instead of waiting for the schedule")
    @PostMapping("/run")
    public Map<String, Object> run() {
        return job.run().<Map<String, Object>>map(id -> Map.of("batchId", id))
                .orElse(Map.of("message", "Nothing to settle (or a run is already in progress)"));
    }

    @GetMapping("/pending")
    public Map<String, Object> pending() {
        return jdbc.queryForMap("SELECT count(*) AS items, COALESCE(sum(amount), 0) AS amount FROM settlement_items WHERE batch_id IS NULL");
    }

    @GetMapping("/batches")
    public List<Map<String, Object>> batches(@RequestParam(defaultValue = "20") int limit) {
        return jdbc.queryForList("SELECT * FROM settlement_batches ORDER BY created_at DESC LIMIT ?", limit);
    }

    @GetMapping("/batches/{id}")
    public Map<String, Object> batch(@PathVariable UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM settlement_batches WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw ApiException.notFound("Batch " + id);
        }
        Map<String, Object> batch = new java.util.LinkedHashMap<>(rows.getFirst());
        batch.put("payouts", jdbc.queryForList("SELECT * FROM settlement_payouts WHERE batch_id = ? ORDER BY merchant_id", id));
        return batch;
    }

    @GetMapping("/batches/{id}/items")
    public List<SettlementItemDto> items(@PathVariable UUID id) {
        return job.items(id);
    }

    @GetMapping(value = "/batches/{id}/file", produces = "text/csv")
    public String file(@PathVariable UUID id) {
        return SettlementJob.toCsv(job.items(id));
    }
}
