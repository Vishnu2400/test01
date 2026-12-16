package com.payments.simulator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Builds one realistic payment request. Target mix:
 * about 85% approved, 10% declined by the issuer, 3% fraud blocks, 2% bad requests (HTTP 400).
 */
public final class TrafficMix {
    public enum Kind { APPROVE, DECLINE, FRAUD, ERROR }

    public record Planned(Kind kind, String label, Map<String, Object> body) {
    }

    private TrafficMix() {
    }

    public static Kind pickKind(double r) {
        if (r < 0.85) return Kind.APPROVE;
        if (r < 0.95) return Kind.DECLINE;
        if (r < 0.98) return Kind.FRAUD;
        return Kind.ERROR;
    }

    public static Planned plan(SimulatorProperties.MerchantProfile m) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Kind kind = pickKind(rnd.nextDouble());
        Map<String, Object> body = base(randomAmount(m), CardCatalog.pick(CardCatalog.GOOD),
                CardCatalog.pick(CardCatalog.NORMAL_COUNTRIES));
        String label = "approve";
        switch (kind) {
            case APPROVE -> {
            }
            case DECLINE -> {
                int c = rnd.nextInt(10);
                if (c < 5) {
                    body.put("cardToken", CardCatalog.pick(CardCatalog.LOW_BALANCE));
                    label = "insufficient_funds";
                } else if (c < 7) {
                    body.put("cardToken", CardCatalog.pick(CardCatalog.BLOCKED_AT_ISSUER));
                    label = "do_not_honor";
                } else if (c < 9) {
                    body.put("cardToken", CardCatalog.pick(CardCatalog.EXPIRED_AT_ISSUER));
                    label = "expired_at_issuer";
                } else {
                    body.put("expiryYear", 2023);
                    label = "expired_card";
                }
            }
            case FRAUD -> {
                int c = rnd.nextInt(3);
                if (c == 0) {
                    body.put("country", CardCatalog.pick(CardCatalog.SANCTIONED_COUNTRIES));
                    label = "blocked_country";
                } else if (c == 1) {
                    body.put("cardToken", CardCatalog.pick(CardCatalog.STOLEN));
                    label = "stolen_card";
                } else {
                    body.put("amount", new BigDecimal(12000 + rnd.nextInt(8000)));
                    label = "very_high_amount";
                }
            }
            case ERROR -> {
                int c = rnd.nextInt(3);
                if (c == 0) {
                    body.put("currency", "XYZ");
                    label = "unsupported_currency";
                } else if (c == 1) {
                    body.remove("cardToken");
                    label = "missing_card";
                } else {
                    body.put("amount", -5);
                    label = "negative_amount";
                }
            }
        }
        return new Planned(kind, label, body);
    }

    static Map<String, Object> base(BigDecimal amount, String token, String country) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amount);
        body.put("currency", "USD");
        body.put("cardToken", token);
        body.put("expiryMonth", 1 + ThreadLocalRandom.current().nextInt(12));
        body.put("expiryYear", 2027 + ThreadLocalRandom.current().nextInt(4));
        body.put("country", country);
        body.put("capture", false);
        return body;
    }

    /** Skewed towards small amounts, like real card traffic. */
    static BigDecimal randomAmount(SimulatorProperties.MerchantProfile m) {
        double min = m.minAmount().doubleValue();
        double max = m.maxAmount().doubleValue();
        double r = Math.pow(ThreadLocalRandom.current().nextDouble(), 2.2);
        return BigDecimal.valueOf(min + r * (max - min)).setScale(2, RoundingMode.HALF_UP);
    }
}
