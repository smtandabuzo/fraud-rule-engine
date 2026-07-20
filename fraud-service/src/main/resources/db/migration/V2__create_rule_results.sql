CREATE TABLE rule_results (
    id              UUID         NOT NULL,
    evaluation_id   UUID         NOT NULL,
    rule_name       VARCHAR(100) NOT NULL,
    triggered       BOOLEAN      NOT NULL,
    score           INT          NOT NULL,
    reason          TEXT,
    evaluated_at    TIMESTAMPTZ  NOT NULL,

    CONSTRAINT pk_rule_results        PRIMARY KEY (id),
    CONSTRAINT fk_rule_results_eval   FOREIGN KEY (evaluation_id)
        REFERENCES fraud_evaluations (id) ON DELETE CASCADE
);

CREATE INDEX idx_rr_evaluation_id ON rule_results (evaluation_id);
