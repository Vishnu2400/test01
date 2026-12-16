package com.payments.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class LedgerRulesTest {
    private static final BigDecimal AMOUNT = new BigDecimal("42.17");

    @Test
    void everyRuleProducesABalancedJournal() {
        assertThat(LedgerRules.isBalanced(LedgerRules.capture(AMOUNT))).isTrue();
        assertThat(LedgerRules.isBalanced(LedgerRules.refund(AMOUNT))).isTrue();
        assertThat(LedgerRules.isBalanced(LedgerRules.settlementFee(new BigDecimal("1.22")))).isTrue();
        assertThat(LedgerRules.isBalanced(LedgerRules.refundNetting(AMOUNT))).isTrue();
    }

    @Test
    void captureMovesMoneyFromCustomerFundsToMerchantPayable() {
        assertThat(LedgerRules.capture(AMOUNT)).containsExactly(
                Posting.debit(LedgerRules.CUSTOMER_FUNDS, AMOUNT),
                Posting.credit(LedgerRules.MERCHANT_PAYABLE, AMOUNT));
    }

    @Test
    void unbalancedJournalIsDetected() {
        assertThat(LedgerRules.isBalanced(List.of(Posting.debit("a", AMOUNT), Posting.credit("b", BigDecimal.ONE))))
                .isFalse();
    }
}
