package com.payments.recon;

/** Kinds of reconciliation breaks. */
public enum ExceptionType {
    /** In our settlement batch but not in the bank's file. */
    MISSING_IN_BANK,
    /** In the bank's file but not in our batch. */
    MISSING_IN_OURS,
    /** Both sides have it, amounts differ. */
    AMOUNT_MISMATCH,
    /** The same charge appears more than once (same idempotency key or same payment). */
    DUPLICATE,
    /** Settled sale with no CAPTURE entry in the ledger. */
    MISSING_LEDGER_ENTRY,
    /** Settled sale with no APPROVED authorization: the authorization team is pulled in. */
    NO_MATCHING_APPROVAL
}
