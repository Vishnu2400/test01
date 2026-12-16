package com.payments.fraud;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param maxAmount      amounts above this add risk; above twice this are blocked
 * @param velocityLimit  payments allowed per card per minute before velocity risk kicks in
 */
@ConfigurationProperties(prefix = "payments.fraud")
public record FraudProperties(BigDecimal maxAmount, int velocityLimit, int reviewScore, int blockScore) {
}
