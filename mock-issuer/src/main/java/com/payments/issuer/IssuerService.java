package com.payments.issuer;

import com.payments.common.CardTokens;
import com.payments.common.ResponseCode;
import com.payments.common.dto.BankSettlementRecord;
import com.payments.common.dto.ClearingRecord;
import com.payments.common.dto.ClearingRequest;
import com.payments.common.dto.IssuerAuthRequest;
import com.payments.common.dto.IssuerAuthResponse;
import com.payments.common.flags.FeatureFlags;
import com.payments.common.logging.LogContext;
import com.payments.common.web.ApiException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
public class IssuerService {
    public static final String FLAG_SLOW = "issuer.slow";
    public static final String FLAG_DOWN = "issuer.down";
    public static final String FLAG_PHANTOM = "issuer.phantom-settlement-record";

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final FeatureFlags flags;
    private final MeterRegistry registry;
    private final Path filesDir;
    private final long slowDelayMs;

    public IssuerService(JdbcTemplate jdbc, FeatureFlags flags, MeterRegistry registry,
                         @Value("${payments.issuer.files-dir}") String filesDir,
                         @Value("${payments.issuer.slow-delay-ms:3000}") long slowDelayMs) {
        this.jdbc = jdbc;
        this.flags = flags;
        this.registry = registry;
        this.filesDir = Path.of(filesDir);
        this.slowDelayMs = slowDelayMs;
    }

    @Transactional
    public IssuerAuthResponse authorize(IssuerAuthRequest req) {
        try (var ctx = LogContext.of(req.paymentId(), req.merchantId())) {
            List<IssuerAuthResponse> existing = jdbc.query(
                    "SELECT id, payment_id, approved, response_code, auth_code FROM issuer_authorizations WHERE payment_id = ?",
                    (rs, i) -> new IssuerAuthResponse(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                            rs.getBoolean(3), rs.getString(4), rs.getString(5)),
                    req.paymentId());
            if (!existing.isEmpty()) {
                log.info("Duplicate authorization request, returning the earlier answer");
                return existing.getFirst();
            }

            List<IssuerDecision.Card> cards = jdbc.query(
                    "SELECT status, balance, expiry_month, expiry_year FROM cards WHERE card_token = ? FOR UPDATE",
                    (rs, i) -> new IssuerDecision.Card(rs.getString(1), rs.getBigDecimal(2), rs.getInt(3), rs.getInt(4)),
                    req.cardToken());
            IssuerDecision.Card card = cards.isEmpty() ? null : cards.getFirst();
            ResponseCode code = IssuerDecision.decide(card, req.amount(), YearMonth.now());

            String authCode = null;
            if (code.isApproved()) {
                jdbc.update("UPDATE cards SET balance = balance - ? WHERE card_token = ?", req.amount(), req.cardToken());
                authCode = String.format("%06d", RANDOM.nextInt(1_000_000));
            }
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO issuer_authorizations (id, payment_id, merchant_id, card_token, amount, currency,
                                                       approved, response_code, auth_code)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    id, req.paymentId(), req.merchantId(), req.cardToken(), req.amount(), req.currency(),
                    code.isApproved(), code.code(), authCode);

            Counter.builder("issuer_authorizations_total").tag("response_code", code.code())
                    .register(registry).increment();
            log.info("Issuer decision {} ({}) for card {}", code.code(), code.message(), CardTokens.mask(req.cardToken()));
            return new IssuerAuthResponse(id, req.paymentId(), code.isApproved(), code.code(), authCode);
        }
    }

    /** Called before the transaction starts, so a slow issuer does not hold a DB connection. */
    public void injectFailures() {
        if (flags.isOn(FLAG_SLOW)) {
            try {
                Thread.sleep(slowDelayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (flags.isOn(FLAG_DOWN)) {
            log.error("Issuer host unavailable (failure flag {} is on)", FLAG_DOWN);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ISSUER_DOWN", "Issuer host unavailable");
        }
    }

    /**
     * Clearing: Settlement sends the batch. The bank settles what it actually authorized, so the
     * file shows the issuer's approved amount for sales. Lines with no approval are left out.
     */
    @Transactional
    public List<BankSettlementRecord> clear(ClearingRequest req) {
        List<BankSettlementRecord> out = new ArrayList<>();
        for (ClearingRecord r : req.records()) {
            List<Map<String, Object>> auths = jdbc.queryForList(
                    "SELECT amount, auth_code FROM issuer_authorizations WHERE payment_id = ? AND approved = true",
                    r.paymentId());
            if (auths.isEmpty()) {
                log.warn("Clearing line for payment {} has no approved authorization at the issuer", r.paymentId());
                continue;
            }
            BigDecimal amount = "SALE".equals(r.type()) ? (BigDecimal) auths.getFirst().get("amount") : r.amount();
            String authCode = (String) auths.getFirst().get("auth_code");
            out.add(new BankSettlementRecord(req.batchId(), r.paymentId(), r.merchantId(), r.type(), amount,
                    r.currency(), authCode));
            if ("SALE".equals(r.type())) {
                jdbc.update("UPDATE issuer_authorizations SET cleared = true WHERE payment_id = ?", r.paymentId());
            }
        }
        if (flags.isOn(FLAG_PHANTOM) && !req.records().isEmpty()) {
            ClearingRecord any = req.records().getFirst();
            out.add(new BankSettlementRecord(req.batchId(), UUID.randomUUID(), any.merchantId(), "SALE",
                    new BigDecimal("19.99"), any.currency(), "999999"));
            log.warn("Added a phantom record to the bank settlement file (failure flag {})", FLAG_PHANTOM);
        }
        for (BankSettlementRecord b : out) {
            jdbc.update("""
                    INSERT INTO clearing_records (batch_id, payment_id, merchant_id, type, amount, currency, auth_code)
                    VALUES (?, ?, ?, ?, ?, ?, ?)""",
                    b.batchId(), b.paymentId(), b.merchantId(), b.type(), b.amount(), b.currency(), b.issuerAuthCode());
        }
        writeFile(req.batchId(), out);
        log.info("Cleared batch {}: {} of {} lines accepted", req.batchId(), out.size(), req.records().size());
        return out;
    }

    public List<BankSettlementRecord> settlementFile(UUID batchId) {
        return jdbc.query("""
                SELECT batch_id, payment_id, merchant_id, type, amount, currency, auth_code
                FROM clearing_records WHERE batch_id = ? ORDER BY id""",
                (rs, i) -> new BankSettlementRecord(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getString(7)),
                batchId);
    }

    public static String toCsv(List<BankSettlementRecord> records) {
        StringBuilder sb = new StringBuilder("batch_id,payment_id,merchant_id,type,amount,currency,auth_code\n");
        records.forEach(r -> sb.append(r.batchId()).append(',').append(r.paymentId()).append(',')
                .append(r.merchantId()).append(',').append(r.type()).append(',').append(r.amount().toPlainString())
                .append(',').append(r.currency()).append(',').append(r.issuerAuthCode()).append('\n'));
        return sb.toString();
    }

    private void writeFile(UUID batchId, List<BankSettlementRecord> records) {
        try {
            Files.createDirectories(filesDir);
            Files.writeString(filesDir.resolve("bank_settlement_" + batchId + ".csv"), toCsv(records));
        } catch (IOException e) {
            log.error("Could not write bank settlement file for batch {}", batchId, e);
        }
    }
}
