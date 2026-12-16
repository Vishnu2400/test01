package com.payments.simulator;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;

/**
 * The fake test cards the mock issuer and fraud service know about (see their Flyway seeds).
 * Good cards use the same formula as mock-issuer V2/V3 migrations.
 */
public final class CardCatalog {
    public static final List<String> GOOD = IntStream.range(0, 200)
            .mapToObj(i -> "tok_" + withLuhnDigit("4" + String.format("%014d", 10_000_000_000_000L + i * 7919L)))
            .toList();
    /** Issuer declines with 51. */
    public static final List<String> LOW_BALANCE = List.of("tok_4200000000000000", "tok_4200000000000315", "tok_4200000000000620");
    /** Issuer declines with 05. */
    public static final List<String> BLOCKED_AT_ISSUER = List.of("tok_5300000000000006", "tok_5300000000000170");
    /** Issuer declines with 54 (card expired in the issuer's records). */
    public static final List<String> EXPIRED_AT_ISSUER = List.of("tok_5400000000000005", "tok_5400000000000138");
    /** On the fraud service's stolen-card list: declined with 59. */
    public static final List<String> STOLEN = List.of("tok_4000000000000259", "tok_4000000000009979");
    /** Fraud blocks these countries. */
    public static final List<String> SANCTIONED_COUNTRIES = List.of("KP", "IR", "SY", "CU");
    public static final List<String> NORMAL_COUNTRIES = List.of("US", "US", "US", "GB", "DE", "FR", "CA", "NL");

    private CardCatalog() {
    }

    static String withLuhnDigit(String partial) {
        for (int d = 0; d <= 9; d++) {
            String candidate = partial + d;
            if (luhn(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException();
    }

    static boolean luhn(String number) {
        int sum = 0;
        boolean dbl = false;
        for (int i = number.length() - 1; i >= 0; i--) {
            int n = number.charAt(i) - '0';
            if (dbl) {
                n *= 2;
                if (n > 9) {
                    n -= 9;
                }
            }
            sum += n;
            dbl = !dbl;
        }
        return sum % 10 == 0;
    }

    static <T> T pick(List<T> list) {
        return list.get(ThreadLocalRandom.current().nextInt(list.size()));
    }
}
