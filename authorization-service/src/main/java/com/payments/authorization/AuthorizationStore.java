package com.payments.authorization;

import com.payments.common.CardTokens;
import com.payments.common.dto.AuthorizationRequest;
import com.payments.common.flags.FeatureFlags;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** All database writes for an authorization. Each method is its own short transaction. */
@Component
@RequiredArgsConstructor
@Slf4j
public class AuthorizationStore {
    public static final String FLAG_HOLD_LEAK = "auth.hold-leak";
    public static final String FLAG_LOST_APPROVAL = "auth.lost-approval-record";

    private final AuthorizationRepository authorizations;
    private final AuthHoldRepository holds;
    private final AuthDecisionAuditRepository audits;
    private final FeatureFlags flags;

    @Value("${payments.auth.hold-duration:P7D}")
    private Duration holdDuration;

    @Transactional(readOnly = true)
    public Optional<Authorization> findByPaymentId(UUID paymentId) {
        return authorizations.findByPaymentId(paymentId);
    }

    @Transactional(readOnly = true)
    public Optional<AuthHold> findHold(UUID paymentId) {
        return holds.findByPaymentId(paymentId);
    }

    /** Before calling the issuer: save a PENDING authorization and place a PENDING hold. */
    @Transactional
    public Authorization createPending(AuthorizationRequest req, Integer riskScore, String fraudDecision) {
        Instant now = Instant.now();
        Authorization a = new Authorization();
        a.setId(UUID.randomUUID());
        a.setPaymentId(req.paymentId());
        a.setMerchantId(req.merchantId());
        a.setCardTokenMasked(CardTokens.mask(req.cardToken()));
        a.setAmount(req.amount());
        a.setCurrency(req.currency());
        a.setStatus(Authorization.PENDING);
        a.setRiskScore(riskScore);
        a.setFraudDecision(fraudDecision);
        a.setCreatedAt(now);
        a.setUpdatedAt(now);
        authorizations.saveAndFlush(a);

        AuthHold h = new AuthHold();
        h.setId(UUID.randomUUID());
        h.setAuthorizationId(a.getId());
        h.setPaymentId(req.paymentId());
        h.setAmount(req.amount());
        h.setCurrency(req.currency());
        h.setStatus(AuthHold.PENDING);
        h.setExpiresAt(now.plus(holdDuration));
        h.setCreatedAt(now);
        h.setUpdatedAt(now);
        holds.save(h);
        return a;
    }

    /** After the issuer answered (or failed): record the decision and settle the hold. */
    @Transactional
    public Authorization complete(UUID authorizationId, Decision d, long latencyMs) {
        Authorization a = authorizations.findById(authorizationId).orElseThrow();
        AuthHold h = holds.findByPaymentId(a.getPaymentId()).orElseThrow();
        Instant now = Instant.now();

        if (d.approved() && flags.isOn(FLAG_LOST_APPROVAL) && Math.floorMod(a.getPaymentId().hashCode(), 10) == 0) {
            // Bug simulation: for about 1 in 10 approvals the answer is returned but the write is lost.
            log.debug("Approval for {} not persisted (failure flag {})", a.getPaymentId(), FLAG_LOST_APPROVAL);
        } else {
            a.setStatus(d.approved() ? Authorization.APPROVED : Authorization.DECLINED);
        }
        a.setResponseCode(d.code().code());
        a.setAuthCode(d.authCode());
        a.setIssuerAuthId(d.issuerAuthId());
        a.setUpdatedAt(now);

        if (d.approved()) {
            h.setStatus(AuthHold.ACTIVE);
        } else if (flags.isOn(FLAG_HOLD_LEAK)) {
            // Bug simulation: decline path forgets to release the hold, money stays reserved.
            log.debug("Hold {} not released after decline (failure flag {})", h.getId(), FLAG_HOLD_LEAK);
        } else {
            h.setStatus(AuthHold.RELEASED);
        }
        h.setUpdatedAt(now);
        audit(a, d, latencyMs);
        return a;
    }

    /** Declined before reaching the issuer (bad card, fraud block): no hold is placed. */
    @Transactional
    public Authorization saveEarlyDecline(AuthorizationRequest req, Decision d, long latencyMs) {
        Instant now = Instant.now();
        Authorization a = new Authorization();
        a.setId(UUID.randomUUID());
        a.setPaymentId(req.paymentId());
        a.setMerchantId(req.merchantId());
        a.setCardTokenMasked(CardTokens.mask(req.cardToken()));
        a.setAmount(req.amount());
        a.setCurrency(req.currency());
        a.setStatus(Authorization.DECLINED);
        a.setResponseCode(d.code().code());
        a.setRiskScore(d.riskScore());
        a.setFraudDecision(d.fraudDecision());
        a.setCreatedAt(now);
        a.setUpdatedAt(now);
        authorizations.saveAndFlush(a);
        audit(a, d, latencyMs);
        return a;
    }

    @Transactional
    public void markHoldCaptured(UUID paymentId) {
        holds.findByPaymentId(paymentId).ifPresent(h -> {
            h.setStatus(AuthHold.CAPTURED);
            h.setUpdatedAt(Instant.now());
        });
    }

    @Transactional
    public int expireOverdueHolds() {
        return holds.expireOverdue();
    }

    private void audit(Authorization a, Decision d, long latencyMs) {
        AuthDecisionAudit audit = new AuthDecisionAudit();
        audit.setPaymentId(a.getPaymentId());
        audit.setAuthorizationId(a.getId());
        audit.setDecision(d.approved() ? Authorization.APPROVED : Authorization.DECLINED);
        audit.setResponseCode(d.code().code());
        audit.setSteps(d.steps());
        audit.setLatencyMs(latencyMs);
        audit.setCreatedAt(Instant.now());
        audits.save(audit);
    }
}
