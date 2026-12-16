package com.payments.ledger;

import com.payments.common.dto.PaymentIdsRequest;
import io.swagger.v3.oas.annotations.Operation;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/ledger")
@RequiredArgsConstructor
public class LedgerController {
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    @Operation(summary = "Balance of every account (debits minus credits)")
    @GetMapping("/accounts")
    public List<Map<String, Object>> accounts() {
        return jdbc.queryForList("""
                SELECT a.code, a.name, a.type,
                       COALESCE(SUM(CASE WHEN e.direction = 'DEBIT' THEN e.amount ELSE -e.amount END), 0) AS balance
                FROM ledger_accounts a LEFT JOIN ledger_entries e ON e.account_code = a.code
                GROUP BY a.code, a.name, a.type ORDER BY a.code""");
    }

    @Operation(summary = "Sum of all debits minus credits. Must always be 0.")
    @GetMapping("/trial-balance")
    public Map<String, Object> trialBalance() {
        return jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END), 0) AS total_debits,
                       COALESCE(SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END), 0) AS total_credits,
                       COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE -amount END), 0) AS difference
                FROM ledger_entries""");
    }

    @GetMapping("/payments/{paymentId}/entries")
    public List<Map<String, Object>> entries(@PathVariable UUID paymentId) {
        return jdbc.queryForList("""
                SELECT id, journal_id, entry_type, account_code, direction, amount, currency, created_at
                FROM ledger_entries WHERE payment_id = ? ORDER BY id""", paymentId);
    }

    @Operation(summary = "Internal: which of these payments have no CAPTURE entry (used by recon)")
    @PostMapping("/internal/missing-captures")
    public List<UUID> missingCaptures(@RequestBody PaymentIdsRequest req) {
        Set<UUID> booked = new HashSet<>();
        List<UUID> ids = req.paymentIds();
        for (int i = 0; i < ids.size(); i += 1000) {
            List<UUID> chunk = ids.subList(i, Math.min(ids.size(), i + 1000));
            booked.addAll(named.queryForList(
                    "SELECT DISTINCT payment_id FROM ledger_entries WHERE entry_type = 'CAPTURE' AND payment_id IN (:ids)",
                    Map.of("ids", chunk), UUID.class));
        }
        return ids.stream().filter(id -> !booked.contains(id)).toList();
    }
}
