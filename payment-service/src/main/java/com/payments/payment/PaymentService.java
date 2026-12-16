package com.payments.payment;

import com.payments.common.dto.AuthorizationRequest;
import com.payments.common.dto.AuthorizationResponse;
import com.payments.common.logging.LogContext;
import com.payments.common.web.ApiException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {
    static final Set<String> SUPPORTED_CURRENCIES = Set.of("USD", "EUR", "GBP");

    private final PaymentTransactions tx;
    private final PaymentRepository payments;
    private final PaymentHistoryRepository history;
    private final AuthorizationClient authClient;
    private final IdempotencyService idempotency;

    public PaymentDtos.Result create(String merchantId, String idempotencyKey, PaymentDtos.CreatePaymentRequest req) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Send an Idempotency-Key header (max 100 chars)");
        }
        if (!SUPPORTED_CURRENCIES.contains(req.currency())) {
            throw ApiException.badRequest("UNSUPPORTED_CURRENCY", "Currency " + req.currency() + " is not supported");
        }
        return idempotency.execute(merchantId, idempotencyKey, req, () -> doCreate(merchantId, idempotencyKey, req));
    }

    private PaymentDtos.PaymentResponse doCreate(String merchantId, String key, PaymentDtos.CreatePaymentRequest req) {
        Payment p = tx.create(merchantId, key, req);
        try (var ctx = LogContext.of(p.getId(), merchantId)) {
            log.info("Payment created: {} {}", req.amount(), req.currency());
            try {
                AuthorizationResponse auth = authClient.authorize(new AuthorizationRequest(p.getId(), merchantId,
                        req.cardToken(), req.expiryMonth(), req.expiryYear(), req.amount(), req.currency(), req.country()));
                p = tx.applyAuthorization(p.getId(), auth);
                log.info("Payment {} with code {}", p.getStatus(), auth.responseCode());
            } catch (Exception e) {
                log.error("Authorization failed after retries, payment marked FAILED: {}", e.toString());
                p = tx.fail(p.getId(), "Authorization unavailable: " + e.getClass().getSimpleName());
            }
            if (req.capture() && p.getStatus() == PaymentStatus.AUTHORIZED) {
                p = tx.capture(p.getId(), merchantId);
                log.info("Payment captured");
            }
            return PaymentDtos.PaymentResponse.from(p);
        }
    }

    public PaymentDtos.PaymentResponse capture(UUID id, String merchantId) {
        try (var ctx = LogContext.of(id, merchantId)) {
            Payment p = tx.capture(id, merchantId);
            log.info("Payment captured");
            return PaymentDtos.PaymentResponse.from(p);
        }
    }

    public PaymentDtos.PaymentResponse refund(UUID id, String merchantId, BigDecimal amount) {
        try (var ctx = LogContext.of(id, merchantId)) {
            Payment p = tx.refund(id, merchantId, amount);
            log.info("Payment refunded: {}", p.getRefundedAmount());
            return PaymentDtos.PaymentResponse.from(p);
        }
    }

    public PaymentDtos.PaymentResponse get(UUID id, String merchantId) {
        Payment p = payments.findById(id).orElseThrow(() -> ApiException.notFound("Payment " + id));
        if (merchantId != null && !merchantId.equals(p.getMerchantId())) {
            throw ApiException.notFound("Payment " + id);
        }
        return PaymentDtos.PaymentResponse.from(p);
    }

    public List<PaymentDtos.PaymentResponse> list(String merchantId, PaymentStatus status, int limit) {
        PageRequest page = PageRequest.of(0, Math.min(Math.max(limit, 1), 200));
        List<Payment> found = status == null
                ? payments.findByMerchantIdOrderByCreatedAtDesc(merchantId, page)
                : payments.findByMerchantIdAndStatusOrderByCreatedAtDesc(merchantId, status, page);
        return found.stream().map(PaymentDtos.PaymentResponse::from).toList();
    }

    public List<PaymentHistory> history(UUID id, String merchantId) {
        get(id, merchantId);
        return history.findByPaymentIdOrderById(id);
    }
}
