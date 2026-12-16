CREATE TABLE payments (
    id                UUID PRIMARY KEY,
    merchant_id       VARCHAR(40)    NOT NULL,
    amount            NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    currency          VARCHAR(3)        NOT NULL,
    card_token        VARCHAR(40)    NOT NULL,
    card_token_masked VARCHAR(40)    NOT NULL,
    expiry_month      INT            NOT NULL,
    expiry_year       INT            NOT NULL,
    country           VARCHAR(2),
    description       VARCHAR(200),
    status            VARCHAR(20)    NOT NULL,
    response_code     VARCHAR(2),
    response_message  VARCHAR(200),
    auth_code         VARCHAR(6),
    authorization_id  UUID,
    captured_amount   NUMERIC(19, 2) NOT NULL DEFAULT 0,
    refunded_amount   NUMERIC(19, 2) NOT NULL DEFAULT 0,
    idempotency_key   VARCHAR(100),
    created_at        TIMESTAMPTZ    NOT NULL,
    updated_at        TIMESTAMPTZ    NOT NULL,
    version           BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX idx_payments_merchant_created ON payments (merchant_id, created_at DESC);
CREATE INDEX idx_payments_status ON payments (status);

CREATE TABLE payment_events (
    id          BIGSERIAL PRIMARY KEY,
    payment_id  UUID        NOT NULL REFERENCES payments (id),
    from_status VARCHAR(20),
    to_status   VARCHAR(20) NOT NULL,
    detail      VARCHAR(200),
    created_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_payment_events_payment ON payment_events (payment_id);

CREATE TABLE idempotency_keys (
    merchant_id     VARCHAR(40)  NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    payment_id      UUID,
    response_body   TEXT,
    created_at      TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (merchant_id, idempotency_key)
);

CREATE TABLE outbox (
    id           UUID PRIMARY KEY,
    aggregate_id UUID         NOT NULL,
    event_type   VARCHAR(40)  NOT NULL,
    topic        VARCHAR(100) NOT NULL,
    message_key  VARCHAR(100) NOT NULL,
    payload      TEXT         NOT NULL,
    trace_parent VARCHAR(60),
    created_at   TIMESTAMPTZ  NOT NULL,
    published_at TIMESTAMPTZ
);
CREATE INDEX idx_outbox_unpublished ON outbox (created_at) WHERE published_at IS NULL;
