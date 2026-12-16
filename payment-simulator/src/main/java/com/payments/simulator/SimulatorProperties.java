package com.payments.simulator;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param services base URLs of each service's admin API, by service name
 */
@ConfigurationProperties(prefix = "simulator")
public record SimulatorProperties(String gatewayUrl, int autostartTps, int maxInFlight, double retryRate,
                                  double refundRate, List<MerchantProfile> merchants, Map<String, String> services) {

    public record MerchantProfile(String id, String apiKey, double weight, BigDecimal minAmount, BigDecimal maxAmount) {
    }
}
