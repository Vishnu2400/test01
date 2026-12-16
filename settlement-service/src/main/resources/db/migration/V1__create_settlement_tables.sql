CREATE TABLE settlement_batches (
    id            UUID PRIMARY KEY,
    status        VARCHAR(20)    NOT NULL,
    item_count    INT,
    total_gross   NUMERIC(19, 2),
    total_refunds NUMERIC(19, 2),
    total_fees    NUMERIC(19, 2),
    total_net     NUMERIC(19, 2),
    file_path     VARCHAR(300),
    created_at    TIMESTAMPTZ    NOT NULL,
    completed_at  TIMESTAMPTZ
);

CREATE TABLE settlement_items (
    id              UUID PRIMARY KEY,
    source_event_id UUID           NOT NULL UNIQUE,
    batch_id        UUID REFERENCES settlement_batches (id),
    payment_id      UUID           NOT NULL,
    merchant_id     VARCHAR(40)    NOT NULL,
    type            VARCHAR(10)    NOT NULL CHECK (type IN ('SALE', 'REFUND')),
    amount          NUMERIC(19, 2) NOT NULL,
    fee             NUMERIC(19, 2),
    currency        VARCHAR(3)     NOT NULL,
    idempotency_key VARCHAR(100),
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_settlement_items_pending ON settlement_items (created_at) WHERE batch_id IS NULL;
CREATE INDEX idx_settlement_items_batch ON settlement_items (batch_id);

-- What each merchant gets paid for a batch.
CREATE TABLE settlement_payouts (
    id                 BIGSERIAL PRIMARY KEY,
    batch_id           UUID           NOT NULL REFERENCES settlement_batches (id),
    merchant_id        VARCHAR(40)    NOT NULL,
    currency           VARCHAR(3)     NOT NULL,
    settlement_account VARCHAR(64),
    sale_count         INT            NOT NULL,
    gross              NUMERIC(19, 2) NOT NULL,
    refunds            NUMERIC(19, 2) NOT NULL,
    fees               NUMERIC(19, 2) NOT NULL,
    net                NUMERIC(19, 2) NOT NULL
);
CREATE INDEX idx_settlement_payouts_batch ON settlement_payouts (batch_id);
