package com.payments.recon;

import com.payments.common.dto.BankSettlementRecord;
import com.payments.common.dto.SettlementItemDto;
import com.payments.common.logging.LogContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Reconciles one settlement batch. Every break becomes a recon_exceptions row, a WARN log line with
 * the paymentId, and an increment of recon_exceptions_total{type} (which fires a Grafana alert).
 */
@Service
@Slf4j
public class ReconService {
    private final Clients clients;
    private final JdbcTemplate jdbc;
    private final MeterRegistry registry;
    private final AtomicLong openExceptions = new AtomicLong();

    public ReconService(Clients clients, JdbcTemplate jdbc, MeterRegistry registry) {
        this.clients = clients;
        this.jdbc = jdbc;
        this.registry = registry;
        Gauge.builder("recon_open_exceptions", openExceptions, AtomicLong::get)
                .description("Reconciliation exceptions not yet resolved").register(registry);
        for (ExceptionType t : ExceptionType.values()) {
            Counter.builder("recon_exceptions_total").tag("type", t.name()).register(registry);
        }
    }

    public UUID reconcile(UUID batchId) {
        UUID runId = UUID.randomUUID();
        jdbc.update("INSERT INTO recon_runs (id, batch_id, status, started_at) VALUES (?, ?, 'RUNNING', now())", runId, batchId);
        try {
            List<SettlementItemDto> ours = clients.ourBatch(batchId);
            List<BankSettlementRecord> bank = clients.bankFile(batchId);
            Matcher.Result result = Matcher.match(ours, bank);
            List<Matcher.Break> breaks = new ArrayList<>(result.breaks());

            Map<UUID, SettlementItemDto> sales = ours.stream().filter(i -> "SALE".equals(i.type()))
                    .collect(Collectors.toMap(SettlementItemDto::paymentId, Function.identity(), (a, b) -> a));
            List<UUID> saleIds = new ArrayList<>(sales.keySet());
            if (!saleIds.isEmpty()) {
                for (UUID id : clients.missingLedgerCaptures(saleIds)) {
                    SettlementItemDto i = sales.get(id);
                    breaks.add(new Matcher.Break(ExceptionType.MISSING_LEDGER_ENTRY, id, i.merchantId(), i.amount(), null,
                            "Settled sale has no CAPTURE entry in the ledger"));
                }
                for (UUID id : clients.missingApprovals(saleIds)) {
                    SettlementItemDto i = sales.get(id);
                    breaks.add(new Matcher.Break(ExceptionType.NO_MATCHING_APPROVAL, id, i.merchantId(), i.amount(), null,
                            "Settled sale has no APPROVED authorization record - authorization team to investigate"));
                }
            }

            for (Matcher.Break b : breaks) {
                save(runId, batchId, b);
            }
            jdbc.update("""
                    UPDATE recon_runs SET status = 'COMPLETED', our_count = ?, bank_count = ?, matched_count = ?,
                           exception_count = ?, finished_at = now() WHERE id = ?""",
                    ours.size(), bank.size(), result.matched(), breaks.size(), runId);
            Counter.builder("recon_runs_total").tag("status", "COMPLETED").register(registry).increment();
            Counter.builder("recon_matched_total").register(registry).increment(result.matched());
            if (breaks.isEmpty()) {
                log.info("Recon of batch {}: {} lines, all matched", batchId, ours.size());
            } else {
                log.warn("Recon of batch {}: {} matched, {} exceptions", batchId, result.matched(), breaks.size());
            }
        } catch (Exception e) {
            log.error("Recon of batch {} failed", batchId, e);
            jdbc.update("UPDATE recon_runs SET status = 'FAILED', error = ?, finished_at = now() WHERE id = ?",
                    e.toString().length() > 500 ? e.toString().substring(0, 500) : e.toString(), runId);
            Counter.builder("recon_runs_total").tag("status", "FAILED").register(registry).increment();
        }
        refreshOpen();
        return runId;
    }

    private void save(UUID runId, UUID batchId, Matcher.Break b) {
        jdbc.update("""
                INSERT INTO recon_exceptions (run_id, batch_id, payment_id, merchant_id, type, our_amount, bank_amount,
                                              details, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'OPEN')""",
                runId, batchId, b.paymentId(), b.merchantId(), b.type().name(), b.ourAmount(), b.bankAmount(), b.details());
        registry.counter("recon_exceptions_total", "type", b.type().name()).increment();
        try (var ctx = LogContext.of(b.paymentId(), b.merchantId())) {
            log.warn("RECON EXCEPTION {}: {} (ours={}, bank={}, batch={})", b.type(), b.details(), b.ourAmount(),
                    b.bankAmount(), batchId);
        }
    }

    /**
     * Ledger postings and authorization writes can arrive late (for example while a consumer is
     * lagging). Every 2 minutes, re-check open MISSING_LEDGER_ENTRY and NO_MATCHING_APPROVAL breaks
     * and auto-resolve the ones that now match. What stays open is a real break.
     */
    @Scheduled(fixedDelayString = "${payments.recon.recheck-interval:PT2M}", initialDelay = 60000)
    public void recheckLateArrivals() {
        recheck(ExceptionType.MISSING_LEDGER_ENTRY, clients::missingLedgerCaptures, "ledger entry arrived late");
        recheck(ExceptionType.NO_MATCHING_APPROVAL, clients::missingApprovals, "approval record arrived late");
        refreshOpen();
    }

    private void recheck(ExceptionType type, Function<List<UUID>, List<UUID>> stillMissing, String note) {
        List<UUID> open = jdbc.queryForList(
                "SELECT DISTINCT payment_id FROM recon_exceptions WHERE status = 'OPEN' AND type = ? LIMIT 5000",
                UUID.class, type.name());
        if (open.isEmpty()) {
            return;
        }
        try {
            Set<UUID> missing = new HashSet<>(stillMissing.apply(open));
            List<UUID> healed = open.stream().filter(id -> !missing.contains(id)).toList();
            for (UUID id : healed) {
                jdbc.update("UPDATE recon_exceptions SET status = 'RESOLVED', resolved_at = now(), "
                        + "resolution_note = 'Auto-resolved: ' || ? WHERE status = 'OPEN' AND type = ? AND payment_id = ?",
                        note, type.name(), id);
            }
            if (!healed.isEmpty()) {
                log.info("Re-check {}: {} auto-resolved, {} still open", type, healed.size(), missing.size());
            }
        } catch (Exception e) {
            log.warn("Re-check of {} failed: {}", type, e.toString());
        }
    }

    @Scheduled(fixedDelay = 30000)
    public void refreshOpen() {
        Long n = jdbc.queryForObject("SELECT count(*) FROM recon_exceptions WHERE status = 'OPEN'", Long.class);
        openExceptions.set(n == null ? 0 : n);
    }
}
