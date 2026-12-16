package com.payments.common;

/**
 * Helpers for fake card tokens. A token looks like "tok_4111111111111111": the digits are a public
 * test card number, never real card data.
 */
public final class CardTokens {
    public static final String PREFIX = "tok_";

    private CardTokens() {
    }

    public static boolean isWellFormed(String token) {
        return token != null && token.startsWith(PREFIX) && token.substring(PREFIX.length()).matches("\\d{12,19}");
    }

    public static String digits(String token) {
        if (!isWellFormed(token)) {
            throw new IllegalArgumentException("Malformed card token");
        }
        return token.substring(PREFIX.length());
    }

    /** Luhn (mod 10) check on the digits of the token. */
    public static boolean passesLuhn(String token) {
        if (!isWellFormed(token)) {
            return false;
        }
        String number = digits(token);
        int sum = 0;
        boolean doubleIt = false;
        for (int i = number.length() - 1; i >= 0; i--) {
            int d = number.charAt(i) - '0';
            if (doubleIt) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }

    /** "tok_4111111111111111" becomes "tok_411111******1111". Safe for logs. */
    public static String mask(String token) {
        if (token == null || token.length() < PREFIX.length() + 10) {
            return "****";
        }
        String d = token.substring(PREFIX.length());
        return PREFIX + d.substring(0, 6) + "*".repeat(d.length() - 10) + d.substring(d.length() - 4);
    }
}
