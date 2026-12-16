package com.payments.settlement;

import com.payments.common.dto.BankSettlementRecord;
import com.payments.common.dto.ClearingRequest;
import com.payments.common.dto.MerchantDto;
import com.payments.common.http.RestClients;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class Clients {
    private final RestClient merchant;
    private final RestClient issuer;
    private final Map<String, MerchantDto> merchants = new ConcurrentHashMap<>();

    public Clients(RestClient.Builder builder,
                   @Value("${payments.merchant.url}") String merchantUrl,
                   @Value("${payments.issuer.url}") String issuerUrl) {
        this.merchant = RestClients.create(builder, merchantUrl, Duration.ofSeconds(1), Duration.ofSeconds(5));
        this.issuer = RestClients.create(builder, issuerUrl, Duration.ofSeconds(1), Duration.ofSeconds(60));
    }

    /** Merchant details for one batch run; the cache is cleared at the start of each run. */
    public MerchantDto merchant(String id) {
        return merchants.computeIfAbsent(id, k -> merchant.get().uri("/merchants/{id}", k).retrieve().body(MerchantDto.class));
    }

    public BigDecimal feeRate(String merchantId) {
        return merchant(merchantId).feeRate();
    }

    public void clearCache() {
        merchants.clear();
    }

    public List<BankSettlementRecord> clear(ClearingRequest request) {
        return issuer.post().uri("/issuer/clearing").body(request).retrieve()
                .body(new ParameterizedTypeReference<>() {
                });
    }
}
