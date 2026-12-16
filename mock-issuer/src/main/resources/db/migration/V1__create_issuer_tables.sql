CREATE TABLE cards (
    card_token   VARCHAR(40) PRIMARY KEY,
    status       VARCHAR(20)    NOT NULL,
    balance      NUMERIC(19, 2) NOT NULL,
    currency     VARCHAR(3)        NOT NULL,
    expiry_month INT            NOT NULL,
    expiry_year  INT            NOT NULL,
    label        VARCHAR(40),
    created_at   TIMESTAMPTZ    NOT NULL DEFAULT now()
);

CREATE TABLE issuer_authorizations (
    id            UUID PRIMARY KEY,
    payment_id    UUID           NOT NULL UNIQUE,
    merchant_id   VARCHAR(40)    NOT NULL,
    card_token    VARCHAR(40)    NOT NULL,
    amount        NUMERIC(19, 2) NOT NULL,
    currency      VARCHAR(3)        NOT NULL,
    approved      BOOLEAN        NOT NULL,
    response_code VARCHAR(2)        NOT NULL,
    auth_code     VARCHAR(6),
    cleared       BOOLEAN        NOT NULL DEFAULT false,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_issuer_auth_created ON issuer_authorizations (created_at);

-- The bank's own settlement file lines, one set per clearing batch.
CREATE TABLE clearing_records (
    id          BIGSERIAL PRIMARY KEY,
    batch_id    UUID           NOT NULL,
    payment_id  UUID           NOT NULL,
    merchant_id VARCHAR(40)    NOT NULL,
    type        VARCHAR(10)    NOT NULL,
    amount      NUMERIC(19, 2) NOT NULL,
    currency    VARCHAR(3)        NOT NULL,
    auth_code   VARCHAR(6),
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now()
);
CREATE INDEX idx_clearing_batch ON clearing_records (batch_id);
