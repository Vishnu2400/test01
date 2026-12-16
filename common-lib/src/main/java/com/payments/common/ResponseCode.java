package com.payments.common;

import java.util.Arrays;

/** ISO 8583 style response codes returned by authorization. */
public enum ResponseCode {
    APPROVED("00", "Approved"),
    DO_NOT_HONOR("05", "Do not honor"),
    INVALID_CARD("14", "Invalid card number"),
    INSUFFICIENT_FUNDS("51", "Insufficient funds"),
    EXPIRED_CARD("54", "Expired card"),
    SUSPECTED_FRAUD("59", "Suspected fraud"),
    ISSUER_UNAVAILABLE("91", "Issuer or switch inoperative"),
    SYSTEM_ERROR("96", "System malfunction");

    private final String code;
    private final String message;

    ResponseCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    public String code() {
        return code;
    }

    public String message() {
        return message;
    }

    public boolean isApproved() {
        return this == APPROVED;
    }

    public static ResponseCode fromCode(String code) {
        return Arrays.stream(values())
                .filter(rc -> rc.code.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown response code " + code));
    }
}
