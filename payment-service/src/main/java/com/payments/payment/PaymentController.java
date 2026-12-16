package com.payments.payment;

import com.payments.common.Headers;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {
    private final PaymentService service;

    @Operation(summary = "Create and authorize a payment. Requires an Idempotency-Key header.")
    @PostMapping
    public ResponseEntity<PaymentDtos.PaymentResponse> create(
            @RequestHeader(Headers.MERCHANT_ID) String merchantId,
            @RequestHeader(value = Headers.IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @Valid @RequestBody PaymentDtos.CreatePaymentRequest req) {
        PaymentDtos.Result result = service.create(merchantId, idempotencyKey, req);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header("Idempotent-Replayed", String.valueOf(result.replayed()))
                .body(result.response());
    }

    @GetMapping("/{id}")
    public PaymentDtos.PaymentResponse get(@PathVariable UUID id,
                                           @RequestHeader(value = Headers.MERCHANT_ID, required = false) String merchantId) {
        return service.get(id, merchantId);
    }

    @GetMapping
    public List<PaymentDtos.PaymentResponse> list(@RequestHeader(Headers.MERCHANT_ID) String merchantId,
                                                  @RequestParam(required = false) PaymentStatus status,
                                                  @RequestParam(defaultValue = "50") int limit) {
        return service.list(merchantId, status, limit);
    }

    @GetMapping("/{id}/history")
    public List<PaymentHistory> history(@PathVariable UUID id,
                                        @RequestHeader(value = Headers.MERCHANT_ID, required = false) String merchantId) {
        return service.history(id, merchantId);
    }

    @PostMapping("/{id}/capture")
    public PaymentDtos.PaymentResponse capture(@PathVariable UUID id,
                                               @RequestHeader(value = Headers.MERCHANT_ID, required = false) String merchantId) {
        return service.capture(id, merchantId);
    }

    @PostMapping("/{id}/refund")
    public PaymentDtos.PaymentResponse refund(@PathVariable UUID id,
                                              @RequestHeader(value = Headers.MERCHANT_ID, required = false) String merchantId,
                                              @Valid @RequestBody(required = false) PaymentDtos.RefundRequest req) {
        return service.refund(id, merchantId, req == null ? null : req.amount());
    }
}
