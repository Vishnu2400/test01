CREATE TABLE recon_runs (
    id              UUID PRIMARY KEY,
    batch_id        UUID        NOT NULL,
    status          VARCHAR(20) NOT NULL,
    our_count       INT,
    bank_count      INT,
    matched_count   INT,
    exception_count INT,
    error           VARCHAR(500),
    started_at      TIMESTAMPTZ NOT NULL,
    finished_at     TIMESTAMPTZ
);
CREATE INDEX idx_recon_runs_batch ON recon_runs (batch_id);

CREATE TABLE recon_exceptions (
    id              BIGSERIAL PRIMARY KEY,
    run_id          UUID        NOT NULL REFERENCES recon_runs (id),
    batch_id        UUID        NOT NULL,
    payment_id      UUID        NOT NULL,
    merchant_id     VARCHAR(40),
    type            VARCHAR(30) NOT NULL,
    our_amount      NUMERIC(19, 2),
    bank_amount     NUMERIC(19, 2),
    details         VARCHAR(500),
    status          VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    resolution_note VARCHAR(500),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    resolved_at     TIMESTAMPTZ
);
CREATE INDEX idx_recon_exceptions_status ON recon_exceptions (status, type);
CREATE INDEX idx_recon_exceptions_payment ON recon_exceptions (payment_id);
