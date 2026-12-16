package com.payments.authorization;

import com.payments.common.dto.AuthorizationRequest;
import com.payments.common.dto.AuthorizationResponse;
import com.payments.common.dto.PaymentIdsRequest;
import com.payments.common.web.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AuthorizationController {
    private final AuthorizationService service;
    private final AuthorizationStore store;
    private final NamedParameterJdbcTemplate jdbc;

    @Operation(summary = "Authorize a card payment")
    @PostMapping("/authorize")
    public AuthorizationResponse authorize(@Valid @RequestBody AuthorizationRequest req) {
        return service.authorize(req);
    }

    @GetMapping("/authorizations/{paymentId}")
    public Map<String, Object> get(@PathVariable UUID paymentId) {
        Authorization a = store.findByPaymentId(paymentId).orElseThrow(() -> ApiException.notFound("Authorization"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("authorization", a);
        out.put("hold", store.findHold(paymentId).orElse(null));
        return out;
    }

    @Operation(summary = "Internal: which of these payments have no APPROVED authorization (used by recon)")
    @PostMapping("/internal/authorizations/missing-approvals")
    public List<UUID> missingApprovals(@RequestBody PaymentIdsRequest req) {
        Set<UUID> approved = new HashSet<>();
        List<UUID> ids = req.paymentIds();
        for (int i = 0; i < ids.size(); i += 1000) {
            List<UUID> chunk = ids.subList(i, Math.min(ids.size(), i + 1000));
            approved.addAll(jdbc.queryForList(
                    "SELECT payment_id FROM authorizations WHERE status = 'APPROVED' AND payment_id IN (:ids)",
                    Map.of("ids", chunk), UUID.class));
        }
        return ids.stream().filter(id -> !approved.contains(id)).toList();
    }
}
