CREATE TABLE merchants (
    id                 VARCHAR(40) PRIMARY KEY,
    name               VARCHAR(200) NOT NULL,
    api_key_hash       VARCHAR(64)  NOT NULL UNIQUE,
    webhook_url        VARCHAR(500) NOT NULL,
    settlement_account VARCHAR(64)  NOT NULL,
    fee_rate           NUMERIC(6, 4) NOT NULL CHECK (fee_rate >= 0 AND fee_rate < 1),
    status             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
