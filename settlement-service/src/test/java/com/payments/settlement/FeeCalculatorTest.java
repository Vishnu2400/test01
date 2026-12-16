package com.payments.settlement;

import static org.assertj.core.api.Assertions.assertThat;

import com.payments.common.dto.SettlementItemDto;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FeeCalculatorTest {
    private static final BigDecimal RATE = new BigDecimal("0.0290");

    @Test
    void feeIsRoundedHalfUpToCents() {
        assertThat(FeeCalculator.fee(new BigDecimal("12.50"), RATE)).isEqualByComparingTo("0.36"); // 0.3625
        assertThat(FeeCalculator.fee(new BigDecimal("15.00"), RATE)).isEqualByComparingTo("0.44"); // 0.435
    }

    @Test
    void correctGrossIsTheSaleAmount() {
        assertThat(FeeCalculator.reportedGross(new BigDecimal("12.50"), RATE, false)).isEqualByComparingTo("12.50");
    }

    @Test
    void roundingBugLosesACent() {
        // net 12.1375 truncated to 12.13, plus fee 0.36 = 12.49 instead of 12.50
        assertThat(FeeCalculator.reportedGross(new BigDecimal("12.50"), RATE, true)).isEqualByComparingTo("12.49");
    }

    @Test
    void netIsGrossMinusRefundsMinusFees() {
        UUID b = UUID.randomUUID();
        var totals = SettlementJob.Totals.of(List.of(
                new SettlementItemDto(b, UUID.randomUUID(), "m", "SALE", new BigDecimal("100.00"), new BigDecimal("2.90"), "USD", "k1"),
                new SettlementItemDto(b, UUID.randomUUID(), "m", "SALE", new BigDecimal("50.00"), new BigDecimal("1.45"), "USD", "k2"),
                new SettlementItemDto(b, UUID.randomUUID(), "m", "REFUND", new BigDecimal("20.00"), BigDecimal.ZERO, "USD", null)));
        assertThat(totals.net()).isEqualByComparingTo("125.65");
        assertThat(totals.saleCount).isEqualTo(2);
    }
}
