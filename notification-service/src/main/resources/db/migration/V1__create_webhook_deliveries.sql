CREATE TABLE webhook_deliveries (
    id          UUID PRIMARY KEY,
    event_id    UUID         NOT NULL UNIQUE,
    payment_id  UUID         NOT NULL,
    merchant_id VARCHAR(40)  NOT NULL,
    url         VARCHAR(500) NOT NULL,
    event_type  VARCHAR(40)  NOT NULL,
    payload     TEXT         NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    attempts    INT          NOT NULL DEFAULT 0,
    last_error  VARCHAR(300),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_webhook_status ON webhook_deliveries (status, created_at);
CREATE INDEX idx_webhook_payment ON webhook_deliveries (payment_id);
