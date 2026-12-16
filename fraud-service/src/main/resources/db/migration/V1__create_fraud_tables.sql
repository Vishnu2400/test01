CREATE TABLE blocked_countries (
    country_code VARCHAR(2) PRIMARY KEY,
    reason       VARCHAR(200)
);

CREATE TABLE blocked_cards (
    card_token VARCHAR(40) PRIMARY KEY,
    reason     VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE fraud_checks (
    id                BIGSERIAL PRIMARY KEY,
    payment_id        UUID          NOT NULL,
    merchant_id       VARCHAR(40)   NOT NULL,
    card_token_masked VARCHAR(40)   NOT NULL,
    amount            NUMERIC(19, 2) NOT NULL,
    currency          VARCHAR(3)       NOT NULL,
    country           VARCHAR(2),
    risk_score        INT           NOT NULL,
    decision          VARCHAR(10)   NOT NULL,
    reasons           VARCHAR(200),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_fraud_checks_payment ON fraud_checks (payment_id);
CREATE INDEX idx_fraud_checks_created ON fraud_checks (created_at);

INSERT INTO blocked_countries (country_code, reason) VALUES
 ('KP', 'Sanctioned'), ('IR', 'Sanctioned'), ('SY', 'Sanctioned'), ('CU', 'Sanctioned');

-- Test cards reported stolen. They are valid at the issuer, so only fraud stops them.
INSERT INTO blocked_cards (card_token, reason) VALUES
 ('tok_4000000000000259', 'Reported stolen'),
 ('tok_4000000000009979', 'Reported stolen');
