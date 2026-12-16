CREATE TABLE ledger_accounts (
    code       VARCHAR(40) PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    type       VARCHAR(20)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);

INSERT INTO ledger_accounts (code, name, type) VALUES
 ('customer_funds',   'Customer funds receivable', 'ASSET'),
 ('merchant_payable', 'Amounts owed to merchants', 'LIABILITY'),
 ('fees_revenue',     'Processing fee revenue',    'REVENUE'),
 ('refunds',          'Refunds clearing',          'LIABILITY');

CREATE TABLE ledger_entries (
    id           BIGSERIAL PRIMARY KEY,
    journal_id   UUID           NOT NULL,
    event_id     UUID           NOT NULL,
    payment_id   UUID           NOT NULL,
    merchant_id  VARCHAR(40)    NOT NULL,
    account_code VARCHAR(40)    NOT NULL REFERENCES ledger_accounts (code),
    direction    VARCHAR(6)     NOT NULL CHECK (direction IN ('DEBIT', 'CREDIT')),
    amount       NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    currency     VARCHAR(3)     NOT NULL,
    entry_type   VARCHAR(30)    NOT NULL,
    created_at   TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_ledger_entries_payment ON ledger_entries (payment_id);
CREATE INDEX idx_ledger_entries_journal ON ledger_entries (journal_id);

-- Entries are immutable: corrections are new reversing entries, never updates or deletes.
CREATE FUNCTION ledger_entries_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries are append-only (% not allowed)', TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_entries_immutable
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION ledger_entries_immutable();

-- Kafka delivers at least once; this table makes booking idempotent.
CREATE TABLE processed_events (
    event_id     UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
