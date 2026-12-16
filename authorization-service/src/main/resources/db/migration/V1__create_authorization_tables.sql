CREATE TABLE authorizations (
    id                UUID PRIMARY KEY,
    payment_id        UUID           NOT NULL UNIQUE,
    merchant_id       VARCHAR(40)    NOT NULL,
    card_token_masked VARCHAR(40)    NOT NULL,
    amount            NUMERIC(19, 2) NOT NULL,
    currency          VARCHAR(3)        NOT NULL,
    status            VARCHAR(20)    NOT NULL,
    response_code     VARCHAR(2),
    auth_code         VARCHAR(6),
    risk_score        INT,
    fraud_decision    VARCHAR(10),
    issuer_auth_id    UUID,
    created_at        TIMESTAMPTZ    NOT NULL,
    updated_at        TIMESTAMPTZ    NOT NULL
);
CREATE INDEX idx_authorizations_created ON authorizations (created_at);

CREATE TABLE auth_holds (
    id               UUID PRIMARY KEY,
    authorization_id UUID           NOT NULL REFERENCES authorizations (id),
    payment_id       UUID           NOT NULL UNIQUE,
    amount           NUMERIC(19, 2) NOT NULL,
    currency         VARCHAR(3)        NOT NULL,
    status           VARCHAR(20)    NOT NULL,
    expires_at       TIMESTAMPTZ    NOT NULL,
    created_at       TIMESTAMPTZ    NOT NULL,
    updated_at       TIMESTAMPTZ    NOT NULL
);
CREATE INDEX idx_auth_holds_status ON auth_holds (status, expires_at);

CREATE TABLE auth_decisions_audit (
    id               BIGSERIAL PRIMARY KEY,
    payment_id       UUID        NOT NULL,
    authorization_id UUID,
    decision         VARCHAR(20) NOT NULL,
    response_code    VARCHAR(2)     NOT NULL,
    steps            VARCHAR(500),
    latency_ms       BIGINT,
    created_at       TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_auth_audit_payment ON auth_decisions_audit (payment_id);
