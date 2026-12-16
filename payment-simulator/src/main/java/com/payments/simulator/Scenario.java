package com.payments.simulator;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The incident scenarios. Each one flips failure flags in one or more services through their
 * /admin/flags endpoint. See docs/SCENARIOS.md for what to expect and how to investigate.
 */
public enum Scenario {
    ISSUER_SLOW("issuer-slow", "Issuer adds a 3 s delay: timeouts, circuit breaker opens, code 91",
            List.of(new Target("mock-issuer", "issuer.slow"))),
    ISSUER_DOWN("issuer-down", "Issuer returns HTTP 500: code 91 declines, issuer error alert",
            List.of(new Target("mock-issuer", "issuer.down"))),
    AUTH_DB_POOL("auth-db-pool", "Authorization leaks DB connections until the pool is exhausted",
            List.of(new Target("authorization-service", "auth.db-pool-leak"))),
    LEDGER_CONSUMER_CRASH("ledger-consumer-crash", "Ledger consumer fails on some messages: lag grows, messages go to the DLQ",
            List.of(new Target("ledger-service", "ledger.consumer-bug"))),
    DUPLICATE_PAYMENTS("duplicate-payments", "Idempotency check disabled by a bug: retries charge twice, recon flags DUPLICATE",
            List.of(new Target("payment-service", "payment.idempotency-disabled"))),
    SETTLEMENT_ROUNDING("settlement-rounding", "Fee rounding bug in settlement: recon flags AMOUNT_MISMATCH",
            List.of(new Target("settlement-service", "settlement.rounding-bug"))),
    HOLD_LEAK("hold-leak", "Authorization holds are not released after a decline",
            List.of(new Target("authorization-service", "auth.hold-leak"))),
    FRAUD_MEMORY_LEAK("fraud-memory-leak", "Fraud service leaks memory: heap rises slowly",
            List.of(new Target("fraud-service", "fraud.memory-leak"))),
    WEBHOOK_DOWN("webhook-down", "Merchant webhook endpoint returns 503: retries, then notifications.dlq",
            List.of(new Target("payment-simulator", "webhook.down"))),
    MISSING_LEDGER_ENTRY("missing-ledger-entry", "Ledger silently skips some captures: recon flags MISSING_LEDGER_ENTRY",
            List.of(new Target("ledger-service", "ledger.skip-entries"))),
    LOST_APPROVAL("lost-approval", "Authorization approves but loses the record: recon flags NO_MATCHING_APPROVAL",
            List.of(new Target("authorization-service", "auth.lost-approval-record"))),
    PHANTOM_BANK_RECORD("phantom-bank-record", "Bank file contains a charge we never made: recon flags MISSING_IN_OURS",
            List.of(new Target("mock-issuer", "issuer.phantom-settlement-record")));

    public record Target(String service, String flag) {
    }

    private final String id;
    private final String description;
    private final List<Target> targets;

    Scenario(String id, String description, List<Target> targets) {
        this.id = id;
        this.description = description;
        this.targets = targets;
    }

    public String id() {
        return id;
    }

    public String description() {
        return description;
    }

    public List<Target> targets() {
        return targets;
    }

    public static Optional<Scenario> byId(String id) {
        return Arrays.stream(values()).filter(s -> s.id.equals(id)).findFirst();
    }
}
