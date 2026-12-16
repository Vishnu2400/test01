package com.payments.authorization;

import com.payments.common.ResponseCode;
import java.util.UUID;

/** Outcome of the authorization steps, before it is saved. */
record Decision(ResponseCode code, String authCode, Integer riskScore, String fraudDecision, UUID issuerAuthId,
                String steps) {
    boolean approved() {
        return code.isApproved();
    }
}
