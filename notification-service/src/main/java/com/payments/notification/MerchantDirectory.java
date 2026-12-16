package com.payments.notification;

import com.payments.common.dto.MerchantDto;
import com.payments.common.http.RestClients;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Looks up merchant webhook URLs from the Merchant Service, cached for 60 seconds. */
@Component
public class MerchantDirectory {
    private final RestClient client;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    record Cached(MerchantDto merchant, Instant expiresAt) {
    }

    public MerchantDirectory(RestClient.Builder builder, @Value("${payments.merchant.url}") String url) {
        this.client = RestClients.create(builder, url, Duration.ofSeconds(1), Duration.ofSeconds(2));
    }

    public MerchantDto get(String merchantId) {
        Cached c = cache.get(merchantId);
        if (c != null && c.expiresAt().isAfter(Instant.now())) {
            return c.merchant();
        }
        MerchantDto m = client.get().uri("/merchants/{id}", merchantId).retrieve().body(MerchantDto.class);
        cache.put(merchantId, new Cached(m, Instant.now().plusSeconds(60)));
        return m;
    }
}
