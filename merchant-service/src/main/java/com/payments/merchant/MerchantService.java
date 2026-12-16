package com.payments.merchant;

import com.payments.common.dto.MerchantDto;
import com.payments.common.web.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class MerchantService {
    private final MerchantRepository repository;

    @Transactional
    public MerchantRequests.Created onboard(MerchantRequests.Create req) {
        String apiKey = ApiKeys.newKey();
        Merchant m = new Merchant();
        m.setId("mer_" + UUID.randomUUID().toString().substring(0, 8));
        m.setName(req.name());
        m.setApiKeyHash(ApiKeys.hash(apiKey));
        m.setWebhookUrl(req.webhookUrl());
        m.setSettlementAccount(req.settlementAccount());
        m.setFeeRate(req.feeRate());
        m.setStatus("ACTIVE");
        m.setCreatedAt(Instant.now());
        m.setUpdatedAt(Instant.now());
        repository.save(m);
        log.info("Onboarded merchant {} ({})", m.getId(), m.getName());
        return new MerchantRequests.Created(m.getId(), m.getName(), apiKey, m.getWebhookUrl(),
                m.getSettlementAccount(), m.getFeeRate(), m.getStatus());
    }

    @Transactional(readOnly = true)
    public List<MerchantDto> list() {
        return repository.findAll().stream().map(Merchant::toDto).toList();
    }

    @Transactional(readOnly = true)
    public MerchantDto get(String id) {
        return repository.findById(id).map(Merchant::toDto).orElseThrow(() -> ApiException.notFound("Merchant " + id));
    }

    @Transactional
    public MerchantDto update(String id, MerchantRequests.Update req) {
        Merchant m = repository.findById(id).orElseThrow(() -> ApiException.notFound("Merchant " + id));
        if (req.webhookUrl() != null) m.setWebhookUrl(req.webhookUrl());
        if (req.feeRate() != null) m.setFeeRate(req.feeRate());
        if (req.status() != null) m.setStatus(req.status());
        m.setUpdatedAt(Instant.now());
        log.info("Updated merchant {}", id);
        return m.toDto();
    }

    /** Used by the API gateway to turn an API key into a merchant. Only active merchants pass. */
    @Transactional(readOnly = true)
    public MerchantDto authenticate(String apiKey) {
        return repository.findByApiKeyHash(ApiKeys.hash(apiKey))
                .filter(m -> "ACTIVE".equals(m.getStatus()))
                .map(Merchant::toDto)
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED,
                        "INVALID_API_KEY", "Unknown or inactive API key"));
    }
}
