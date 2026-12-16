package com.payments.authorization;

import com.payments.common.ResponseCode;
import com.payments.common.Topics;
import com.payments.common.dto.*;
import com.payments.common.events.AuthEvent;
import com.payments.common.kafka.EventJson;
import com.payments.common.logging.LogContext;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

/**
 * Authorization flow: validate card, check fraud, place a hold, ask the issuer, save the decision.
 * Idempotent on paymentId: a retried request gets the saved answer, the issuer is not called again.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthorizationService {
    private final AuthorizationStore store;
    private final FraudClient fraudClient;
    private final IssuerClient issuerClient;
    private final AuthMetrics metrics;
    private final ConnectionLeaker leaker;
    private final KafkaTemplate<String, String> kafka;

    public AuthorizationResponse authorize(AuthorizationRequest req) {
        try (var ctx = LogContext.of(req.paymentId(), req.merchantId())) {
            Optional<Authorization> existing = store.findByPaymentId(req.paymentId());
            if (existing.isPresent()) {
                log.info("Authorization already exists for this payment, returning it");
                return toResponse(existing.get());
            }
            long start = System.nanoTime();
            leaker.maybeLeak();

            Authorization saved;
            Decision decision;
            Optional<ResponseCode> invalid = CardValidator.validate(req.cardToken(), req.expiryMonth(),
                    req.expiryYear(), YearMonth.now());
            if (invalid.isPresent()) {
                decision = new Decision(invalid.get(), null, null, null, null, "VALIDATE:" + invalid.get().code());
                saved = store.saveEarlyDecline(req, decision, elapsedMs(start));
            } else {
                FraudCheckResponse fraud = fraudClient.check(new FraudCheckRequest(req.paymentId(), req.merchantId(),
                        req.cardToken(), req.amount(), req.currency(), req.country()));
                String fraudStep = "VALIDATE:OK FRAUD:" + fraud.decision() + "(" + fraud.riskScore() + ")";
                if (fraud.decision() == FraudDecision.BLOCK) {
                    decision = new Decision(ResponseCode.SUSPECTED_FRAUD, null, fraud.riskScore(),
                            fraud.decision().name(), null, fraudStep + " " + fraud.reasons());
                    saved = store.saveEarlyDecline(req, decision, elapsedMs(start));
                } else {
                    Authorization pending;
                    try {
                        pending = store.createPending(req, fraud.riskScore(), fraud.decision().name());
                    } catch (DataIntegrityViolationException race) {
                        log.info("Concurrent authorization for the same payment, returning the other one");
                        return toResponse(store.findByPaymentId(req.paymentId()).orElseThrow());
                    }
                    decision = askIssuer(req, fraud, fraudStep);
                    saved = store.complete(pending.getId(), decision, elapsedMs(start));
                }
            }

            Duration latency = Duration.ofNanos(System.nanoTime() - start);
            metrics.recordDecision(decision.approved(), decision.code().code(), latency);
            publish(saved, decision);
            log.info("Authorization {} code={} ({}) in {} ms", decision.approved() ? "APPROVED" : "DECLINED",
                    decision.code().code(), decision.code().message(), latency.toMillis());
            return toResponse(saved, decision);
        }
    }

    private Decision askIssuer(AuthorizationRequest req, FraudCheckResponse fraud, String steps) {
        try {
            IssuerAuthResponse r = issuerClient.authorize(new IssuerAuthRequest(req.paymentId(), req.merchantId(),
                    req.cardToken(), req.expiryMonth(), req.expiryYear(), req.amount(), req.currency()));
            metrics.issuerCall(true);
            return new Decision(ResponseCode.fromCode(r.responseCode()), r.authCode(), fraud.riskScore(),
                    fraud.decision().name(), r.issuerAuthId(), steps + " ISSUER:" + r.responseCode());
        } catch (Exception e) {
            String reason = IssuerClient.errorReason(e);
            metrics.issuerCall(false);
            metrics.issuerError(reason);
            log.warn("Issuer call failed ({}), declining with 91: {}", reason, e.getMessage());
            return new Decision(ResponseCode.ISSUER_UNAVAILABLE, null, fraud.riskScore(), fraud.decision().name(),
                    null, steps + " ISSUER:ERROR(" + reason + ")");
        }
    }

    private void publish(Authorization a, Decision d) {
        AuthEvent event = new AuthEvent(UUID.randomUUID(),
                d.approved() ? AuthEvent.AUTH_APPROVED : AuthEvent.AUTH_DECLINED,
                a.getId(), a.getPaymentId(), a.getMerchantId(), a.getAmount(), a.getCurrency(),
                d.code().code(), d.riskScore(), Instant.now());
        kafka.send(Topics.AUTH_EVENTS, a.getPaymentId().toString(), EventJson.write(event))
                .whenComplete((r, ex) -> {
                    if (ex != null) {
                        log.error("Could not publish auth event for {}", a.getPaymentId(), ex);
                    }
                });
    }

    private AuthorizationResponse toResponse(Authorization a) {
        ResponseCode code = a.getResponseCode() == null ? ResponseCode.SYSTEM_ERROR : ResponseCode.fromCode(a.getResponseCode());
        Instant holdExpiry = store.findHold(a.getPaymentId()).map(AuthHold::getExpiresAt).orElse(null);
        return new AuthorizationResponse(a.getId(), a.getPaymentId(), code.isApproved(), code.code(), code.message(),
                a.getAuthCode(), a.getRiskScore(), a.getFraudDecision(), code.isApproved() ? holdExpiry : null);
    }

    private AuthorizationResponse toResponse(Authorization a, Decision d) {
        Instant holdExpiry = d.approved() ? store.findHold(a.getPaymentId()).map(AuthHold::getExpiresAt).orElse(null) : null;
        return new AuthorizationResponse(a.getId(), a.getPaymentId(), d.approved(), d.code().code(), d.code().message(),
                d.authCode(), d.riskScore(), d.fraudDecision(), holdExpiry);
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
