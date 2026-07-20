CREATE TABLE fraud_evaluations (
    id              UUID        NOT NULL,
    transaction_id  VARCHAR(255) NOT NULL,
    external_ref    VARCHAR(255) NOT NULL,
    customer_id     VARCHAR(255) NOT NULL,
    account_id      VARCHAR(255) NOT NULL,
    merchant_id     VARCHAR(255) NOT NULL,
    amount          NUMERIC(19, 4) NOT NULL,
    currency        VARCHAR(3)  NOT NULL,
    decision        VARCHAR(20) NOT NULL,
    risk_score      INT         NOT NULL,
    evaluated_at    TIMESTAMPTZ NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_fraud_evaluations PRIMARY KEY (id),
    CONSTRAINT uq_fraud_evaluations_transaction_id UNIQUE (transaction_id)
);

CREATE INDEX idx_fe_customer_id  ON fraud_evaluations (customer_id);
CREATE INDEX idx_fe_decision      ON fraud_evaluations (decision);
CREATE INDEX idx_fe_evaluated_at  ON fraud_evaluations (evaluated_at DESC);
