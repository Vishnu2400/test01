package com.payments.settlement;

import com.payments.common.Topics;
import com.payments.common.dto.ClearingRecord;
import com.payments.common.dto.ClearingRequest;
import com.payments.common.dto.SettlementItemDto;
import com.payments.common.events.SettlementEvent;
import com.payments.common.flags.FeatureFlags;
import com.payments.common.kafka.EventJson;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The settlement batch run:
 * 1. claim pending items older than the cutoff into a new batch,
 * 2. work out fees and per-merchant payouts (gross - fees - refunds),
 * 3. write the CSV settlement file,
 * 4. send the batch to the card network for clearing,
 * 5. publish BATCH_ITEMS chunks and BATCH_COMPLETED on settlement.events.
 */
@Component
@Slf4j
public class SettlementJob {
    public static final String FLAG_ROUNDING_BUG = "settlement.rounding-bug";
    private static final int CHUNK = 500;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final Clients clients;
    private final KafkaTemplate<String, String> kafka;
    private final FeatureFlags flags;
    private final MeterRegistry registry;
    private final Path filesDir;
    private final String mode;
    private final int cutoffSeconds;
    private final ReentrantLock running = new ReentrantLock();
    private final AtomicReference<Double> lastNet = new AtomicReference<>(0.0);

    public SettlementJob(JdbcTemplate jdbc, TransactionTemplate tx, Clients clients, KafkaTemplate<String, String> kafka,
                         FeatureFlags flags, MeterRegistry registry,
                         @Value("${payments.settlement.files-dir}") String filesDir,
                         @Value("${payments.settlement.mode:simulation}") String mode,
                         @Value("${payments.settlement.cutoff-seconds:15}") int cutoffSeconds) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.clients = clients;
        this.kafka = kafka;
        this.flags = flags;
        this.registry = registry;
        this.filesDir = Path.of(filesDir);
        this.mode = mode;
        this.cutoffSeconds = cutoffSeconds;
        Gauge.builder("settlement_last_batch_net_amount", lastNet, AtomicReference::get)
                .description("Net payout amount of the last settlement batch").register(registry);
    }

    /** Simulation mode: run every few minutes (default 5). */
    @Scheduled(fixedDelayString = "${payments.settlement.interval:PT5M}",
            initialDelayString = "${payments.settlement.interval:PT5M}")
    public void simulationTick() {
        if ("simulation".equals(mode)) {
            run();
        }
    }

    /** Real mode: once a day at the cut-off time. */
    @Scheduled(cron = "${payments.settlement.cron:0 0 23 * * *}")
    public void dailyTick() {
        if ("real".equals(mode)) {
            run();
        }
    }

    public Optional<UUID> run() {
        if (!running.tryLock()) {
            log.warn("Settlement run already in progress, skipping");
            return Optional.empty();
        }
        try {
            return doRun();
        } finally {
            running.unlock();
        }
    }

    private Optional<UUID> doRun() {
        clients.clearCache();
        UUID batchId = UUID.randomUUID();
        boolean roundingBug = flags.isOn(FLAG_ROUNDING_BUG);

        List<SettlementItemDto> items = tx.execute(s -> claimAndPrice(batchId, roundingBug));
        if (items == null || items.isEmpty()) {
            log.info("No captured payments to settle");
            return Optional.empty();
        }

        Totals totals = Totals.of(items);
        Path file = writeFile(batchId, items);
        String status = clearWithNetwork(batchId, items);
        jdbc.update("""
                UPDATE settlement_batches SET status = ?, item_count = ?, total_gross = ?, total_refunds = ?,
                       total_fees = ?, total_net = ?, file_path = ?, completed_at = now() WHERE id = ?""",
                status, items.size(), totals.gross, totals.refunds, totals.fees, totals.net(),
                file == null ? null : file.toString(), batchId);
        publish(batchId, items, totals);

        registry.summary("settlement_batch_amount").record(totals.net().doubleValue());
        DistributionSummary.builder("settlement_batch_items").register(registry).record(items.size());
        Counter.builder("settlement_batches_total").tag("status", status).register(registry).increment();
        lastNet.set(totals.net().doubleValue());
        log.info("Settlement batch {} {}: {} items, gross {}, refunds {}, fees {}, net {}", batchId, status,
                items.size(), totals.gross, totals.refunds, totals.fees, totals.net());
        return Optional.of(batchId);
    }

    private List<SettlementItemDto> claimAndPrice(UUID batchId, boolean roundingBug) {
        jdbc.update("INSERT INTO settlement_batches (id, status, created_at) VALUES (?, 'CREATED', now())", batchId);
        int claimed = jdbc.update("""
                UPDATE settlement_items SET batch_id = ?
                WHERE batch_id IS NULL AND created_at < now() - make_interval(secs => ?)""", batchId, cutoffSeconds);
        if (claimed == 0) {
            jdbc.update("DELETE FROM settlement_batches WHERE id = ?", batchId);
            return List.of();
        }
        List<SettlementItemDto> raw = items(batchId);
        List<SettlementItemDto> priced = new ArrayList<>(raw.size());
        List<Object[]> updates = new ArrayList<>(raw.size());
        for (SettlementItemDto i : raw) {
            BigDecimal amount = i.amount();
            BigDecimal fee = BigDecimal.ZERO.setScale(2);
            if ("SALE".equals(i.type())) {
                BigDecimal rate = clients.feeRate(i.merchantId());
                fee = FeeCalculator.fee(i.amount(), rate);
                amount = FeeCalculator.reportedGross(i.amount(), rate, roundingBug);
            }
            priced.add(new SettlementItemDto(batchId, i.paymentId(), i.merchantId(), i.type(), amount, fee,
                    i.currency(), i.idempotencyKey()));
            updates.add(new Object[]{amount, fee, batchId, i.paymentId(), i.type()});
        }
        jdbc.batchUpdate("UPDATE settlement_items SET amount = ?, fee = ? WHERE batch_id = ? AND payment_id = ? AND type = ?",
                updates);

        Map<String, List<SettlementItemDto>> byMerchant = priced.stream()
                .collect(Collectors.groupingBy(i -> i.merchantId() + "|" + i.currency()));
        byMerchant.forEach((key, list) -> {
            Totals t = Totals.of(list);
            SettlementItemDto first = list.getFirst();
            jdbc.update("""
                    INSERT INTO settlement_payouts (batch_id, merchant_id, currency, settlement_account, sale_count,
                                                    gross, refunds, fees, net)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    batchId, first.merchantId(), first.currency(), clients.merchant(first.merchantId()).settlementAccount(),
                    t.saleCount, t.gross, t.refunds, t.fees, t.net());
        });
        return priced;
    }

    private String clearWithNetwork(UUID batchId, List<SettlementItemDto> items) {
        List<ClearingRecord> records = items.stream()
                .map(i -> new ClearingRecord(i.paymentId(), i.merchantId(), i.type(), i.amount(), i.currency()))
                .toList();
        try {
            int accepted = clients.clear(new ClearingRequest(batchId, records)).size();
            log.info("Card network accepted {} of {} clearing lines for batch {}", accepted, records.size(), batchId);
            return "CLEARED";
        } catch (Exception e) {
            log.error("Clearing failed for batch {}: {}", batchId, e.toString());
            return "CLEARING_FAILED";
        }
    }

    private void publish(UUID batchId, List<SettlementItemDto> items, Totals totals) {
        for (int i = 0; i < items.size(); i += CHUNK) {
            List<SettlementEvent.Item> chunk = items.subList(i, Math.min(items.size(), i + CHUNK)).stream()
                    .map(x -> new SettlementEvent.Item(x.paymentId(), x.merchantId(), x.type(), x.amount(), x.fee(), x.currency()))
                    .toList();
            send(new SettlementEvent(UUID.randomUUID(), SettlementEvent.BATCH_ITEMS, batchId, chunk, null, chunk.size(),
                    Instant.now()));
        }
        send(new SettlementEvent(UUID.randomUUID(), SettlementEvent.BATCH_COMPLETED, batchId, List.of(), totals.net(),
                items.size(), Instant.now()));
    }

    private void send(SettlementEvent event) {
        try {
            kafka.send(Topics.SETTLEMENT_EVENTS, event.batchId().toString(), EventJson.write(event)).get();
        } catch (Exception e) {
            throw new IllegalStateException("Could not publish settlement event", e);
        }
    }

    public List<SettlementItemDto> items(UUID batchId) {
        return jdbc.query("""
                SELECT batch_id, payment_id, merchant_id, type, amount, fee, currency, idempotency_key
                FROM settlement_items WHERE batch_id = ? ORDER BY created_at""",
                (rs, n) -> new SettlementItemDto(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7), rs.getString(8)),
                batchId);
    }

    public static String toCsv(List<SettlementItemDto> items) {
        StringBuilder sb = new StringBuilder("batch_id,merchant_id,payment_id,type,amount,fee,currency\n");
        for (SettlementItemDto i : items) {
            sb.append(i.batchId()).append(',').append(i.merchantId()).append(',').append(i.paymentId()).append(',')
                    .append(i.type()).append(',').append(i.amount().toPlainString()).append(',')
                    .append(i.fee() == null ? "" : i.fee().toPlainString()).append(',').append(i.currency()).append('\n');
        }
        return sb.toString();
    }

    private Path writeFile(UUID batchId, List<SettlementItemDto> items) {
        try {
            Files.createDirectories(filesDir);
            Path file = filesDir.resolve("settlement_" + batchId + ".csv");
            Files.writeString(file, toCsv(items));
            return file;
        } catch (IOException e) {
            log.error("Could not write settlement file for batch {}", batchId, e);
            return null;
        }
    }

    /** Running totals for a list of items. Net = gross sales - refunds - fees. */
    static final class Totals {
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal refunds = BigDecimal.ZERO;
        BigDecimal fees = BigDecimal.ZERO;
        int saleCount;

        static Totals of(List<SettlementItemDto> items) {
            Totals t = new Totals();
            for (SettlementItemDto i : items) {
                if ("SALE".equals(i.type())) {
                    t.gross = t.gross.add(i.amount());
                    t.fees = t.fees.add(i.fee());
                    t.saleCount++;
                } else {
                    t.refunds = t.refunds.add(i.amount());
                }
            }
            return t;
        }

        BigDecimal net() {
            return gross.subtract(refunds).subtract(fees);
        }
    }
}
