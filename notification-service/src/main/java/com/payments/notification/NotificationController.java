package com.payments.notification;

import com.payments.common.Topics;
import com.payments.common.kafka.EventJson;
import com.payments.common.web.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationController {
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;

    @GetMapping("/deliveries")
    public List<Map<String, Object>> deliveries(@RequestParam(required = false) String status,
                                                @RequestParam(defaultValue = "50") int limit) {
        String sql = "SELECT id, payment_id, merchant_id, url, event_type, status, attempts, last_error, created_at, updated_at "
                + "FROM webhook_deliveries " + (status == null ? "" : "WHERE status = ? ") + "ORDER BY created_at DESC LIMIT ?";
        return status == null ? jdbc.queryForList(sql, limit) : jdbc.queryForList(sql, status, limit);
    }

    @GetMapping("/deliveries/summary")
    public List<Map<String, Object>> summary() {
        return jdbc.queryForList("SELECT status, count(*) AS count FROM webhook_deliveries GROUP BY status ORDER BY status");
    }

    @Operation(summary = "Send a dead-lettered webhook again")
    @PostMapping("/deliveries/{id}/redeliver")
    public Map<String, Object> redeliver(@PathVariable UUID id) {
        List<WebhookJob> jobs = jdbc.query(
                "SELECT id, payment_id, merchant_id, url, event_type, payload FROM webhook_deliveries WHERE id = ?",
                (rs, i) -> new WebhookJob(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6)), id);
        if (jobs.isEmpty()) {
            throw ApiException.notFound("Delivery " + id);
        }
        WebhookJob job = jobs.getFirst();
        jdbc.update("UPDATE webhook_deliveries SET status = 'PENDING', updated_at = now() WHERE id = ?", id);
        kafka.send(Topics.NOTIFICATIONS, job.paymentId().toString(), EventJson.write(job));
        return Map.of("status", "requeued", "deliveryId", id);
    }
}
