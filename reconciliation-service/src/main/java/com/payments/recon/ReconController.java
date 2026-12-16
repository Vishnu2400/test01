package com.payments.recon;

import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/recon")
@RequiredArgsConstructor
public class ReconController {
    private final ReconService recon;
    private final JdbcTemplate jdbc;

    @Operation(summary = "Reconcile a settlement batch again")
    @PostMapping("/runs")
    public Map<String, Object> run(@RequestParam UUID batchId) {
        return Map.of("runId", recon.reconcile(batchId));
    }

    @GetMapping("/runs")
    public List<Map<String, Object>> runs(@RequestParam(defaultValue = "20") int limit) {
        return jdbc.queryForList("SELECT * FROM recon_runs ORDER BY started_at DESC LIMIT ?", limit);
    }

    @GetMapping("/exceptions")
    public List<Map<String, Object>> exceptions(@RequestParam(defaultValue = "OPEN") String status,
                                                @RequestParam(required = false) String type,
                                                @RequestParam(defaultValue = "100") int limit) {
        if (type == null) {
            return jdbc.queryForList("SELECT * FROM recon_exceptions WHERE status = ? ORDER BY id DESC LIMIT ?", status, limit);
        }
        return jdbc.queryForList("SELECT * FROM recon_exceptions WHERE status = ? AND type = ? ORDER BY id DESC LIMIT ?",
                status, type, limit);
    }

    @GetMapping("/exceptions/summary")
    public List<Map<String, Object>> summary() {
        return jdbc.queryForList("SELECT type, status, count(*) AS count FROM recon_exceptions GROUP BY type, status ORDER BY type");
    }

    @Operation(summary = "Mark an exception as resolved, with a note (for example the Jira ticket)")
    @PostMapping("/exceptions/{id}/resolve")
    public Map<String, Object> resolve(@PathVariable long id, @RequestBody(required = false) Map<String, String> body) {
        String note = body == null ? null : body.get("note");
        jdbc.update("UPDATE recon_exceptions SET status = 'RESOLVED', resolved_at = now(), resolution_note = ? WHERE id = ?",
                note, id);
        recon.refreshOpen();
        return jdbc.queryForMap("SELECT * FROM recon_exceptions WHERE id = ?", id);
    }
}
