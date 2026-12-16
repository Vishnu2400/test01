package com.payments.ledger;

import java.math.BigDecimal;
import java.util.List;

/**
 * Which accounts move for each business event. Every journal is balanced (debits = credits).
 *
 * <pre>
 * Capture         Dr customer_funds   Cr merchant_payable   (we owe the merchant)
 * Refund          Dr refunds          Cr customer_funds     (money goes back to the cardholder)
 * Settlement fee  Dr merchant_payable Cr fees_revenue       (our fee comes out of the payout)
 * Refund netting  Dr merchant_payable Cr refunds            (refunds are taken from the payout)
 * </pre>
 */
public final class LedgerRules {
    public static final String CUSTOMER_FUNDS = "customer_funds";
    public static final String MERCHANT_PAYABLE = "merchant_payable";
    public static final String FEES_REVENUE = "fees_revenue";
    public static final String REFUNDS = "refunds";

    private LedgerRules() {
    }

    public static List<Posting> capture(BigDecimal amount) {
        return List.of(Posting.debit(CUSTOMER_FUNDS, amount), Posting.credit(MERCHANT_PAYABLE, amount));
    }

    public static List<Posting> refund(BigDecimal amount) {
        return List.of(Posting.debit(REFUNDS, amount), Posting.credit(CUSTOMER_FUNDS, amount));
    }

    public static List<Posting> settlementFee(BigDecimal fee) {
        return List.of(Posting.debit(MERCHANT_PAYABLE, fee), Posting.credit(FEES_REVENUE, fee));
    }

    public static List<Posting> refundNetting(BigDecimal amount) {
        return List.of(Posting.debit(MERCHANT_PAYABLE, amount), Posting.credit(REFUNDS, amount));
    }

    public static boolean isBalanced(List<Posting> postings) {
        return postings.stream().map(Posting::signed).reduce(BigDecimal.ZERO, BigDecimal::add).signum() == 0;
    }
}
