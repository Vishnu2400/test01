package com.payments.payment;

import com.payments.common.CardTokens;
import com.payments.common.ResponseCode;
import com.payments.common.dto.AuthorizationResponse;
import com.payments.common.events.PaymentEventType;
import com.payments.common.web.ApiException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every state change of a payment, each in one short transaction that also writes the history
 * row and (where needed) the outbox event. Remote calls never happen inside these transactions.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentTransactions {
    private final PaymentRepository payments;
    private final PaymentHistoryRepository history;
    private final OutboxWriter outbox;
    private final MeterRegistry registry;

    @Transactional
    public Payment create(String merchantId, String idempotencyKey, PaymentDtos.CreatePaymentRequest req) {
        Instant now = Instant.now();
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setMerchantId(merchantId);
        p.setAmount(req.amount());
        p.setCurrency(req.currency());
        p.setCardToken(req.cardToken());
        p.setCardTokenMasked(CardTokens.mask(req.cardToken()));
        p.setExpiryMonth(req.expiryMonth());
        p.setExpiryYear(req.expiryYear());
        p.setCountry(req.country());
        p.setDescription(req.description());
        p.setStatus(PaymentStatus.CREATED);
        p.setCapturedAmount(BigDecimal.ZERO);
        p.setRefundedAmount(BigDecimal.ZERO);
        p.setIdempotencyKey(idempotencyKey);
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        payments.save(p);
        record(p, null, "created");
        return p;
    }

    @Transactional
    public Payment applyAuthorization(UUID paymentId, AuthorizationResponse auth) {
        Payment p = payments.findForUpdate(paymentId).orElseThrow();
        PaymentStatus target = auth.approved() ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED;
        PaymentStatus from = p.transitionTo(target);
        p.setResponseCode(auth.responseCode());
        p.setResponseMessage(auth.responseMessage());
        p.setAuthCode(auth.authCode());
        p.setAuthorizationId(auth.authorizationId());
        record(p, from, "auth " + auth.responseCode());
        outbox.paymentEvent(p, auth.approved() ? PaymentEventType.PAYMENT_AUTHORIZED : PaymentEventType.PAYMENT_DECLINED,
                p.getAmount());
        return p;
    }

    @Transactional
    public Payment fail(UUID paymentId, String reason) {
        Payment p = payments.findForUpdate(paymentId).orElseThrow();
        PaymentStatus from = p.transitionTo(PaymentStatus.FAILED);
        p.setResponseCode(ResponseCode.SYSTEM_ERROR.code());
        p.setResponseMessage(reason.length() > 200 ? reason.substring(0, 200) : reason);
        record(p, from, "failed");
        outbox.paymentEvent(p, PaymentEventType.PAYMENT_FAILED, p.getAmount());
        return p;
    }

    @Transactional
    public Payment capture(UUID paymentId, String merchantId) {
        Payment p = loadOwned(paymentId, merchantId);
        PaymentStatus from = p.transitionTo(PaymentStatus.CAPTURED);
        p.setCapturedAmount(p.getAmount());
        record(p, from, "captured");
        outbox.paymentEvent(p, PaymentEventType.PAYMENT_CAPTURED, p.getAmount());
        return p;
    }

    @Transactional
    public Payment refund(UUID paymentId, String merchantId, BigDecimal amount) {
        Payment p = loadOwned(paymentId, merchantId);
        BigDecimal refund = amount == null ? p.getCapturedAmount() : amount;
        if (refund.compareTo(p.getCapturedAmount()) > 0) {
            throw ApiException.badRequest("REFUND_TOO_LARGE", "Refund " + refund + " is more than captured "
                    + p.getCapturedAmount());
        }
        PaymentStatus from = p.transitionTo(PaymentStatus.REFUNDED);
        p.setRefundedAmount(refund);
        record(p, from, "refunded " + refund);
        outbox.paymentEvent(p, PaymentEventType.PAYMENT_REFUNDED, refund);
        return p;
    }

    /** Called from settlement events. Payments refunded before settlement stay REFUNDED. */
    @Transactional
    public void markSettled(UUID paymentId) {
        payments.findForUpdate(paymentId).ifPresent(p -> {
            if (p.getStatus() == PaymentStatus.CAPTURED) {
                PaymentStatus from = p.transitionTo(PaymentStatus.SETTLED);
                record(p, from, "settled");
                outbox.paymentEvent(p, PaymentEventType.PAYMENT_SETTLED, p.getCapturedAmount());
            } else {
                log.debug("Payment {} is {} so it is not marked settled", paymentId, p.getStatus());
            }
        });
    }

    private Payment loadOwned(UUID paymentId, String merchantId) {
        Payment p = payments.findForUpdate(paymentId).orElseThrow(() -> ApiException.notFound("Payment " + paymentId));
        if (merchantId != null && !merchantId.equals(p.getMerchantId())) {
            throw ApiException.notFound("Payment " + paymentId);
        }
        return p;
    }

    private void record(Payment p, PaymentStatus from, String detail) {
        PaymentHistory h = new PaymentHistory();
        h.setPaymentId(p.getId());
        h.setFromStatus(from == null ? null : from.name());
        h.setToStatus(p.getStatus().name());
        h.setDetail(detail);
        h.setCreatedAt(Instant.now());
        history.save(h);
        Counter.builder("payments_total").tag("status", p.getStatus().name()).tag("merchant", p.getMerchantId())
                .description("Payments reaching each status").register(registry).increment();
    }
}
