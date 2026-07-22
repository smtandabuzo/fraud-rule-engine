CREATE TABLE api_keys (
    id           UUID         NOT NULL,
    client_name  VARCHAR(100) NOT NULL,
    key_hash     VARCHAR(255) NOT NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMPTZ,

    CONSTRAINT pk_api_keys         PRIMARY KEY (id),
    CONSTRAINT uq_api_keys_client  UNIQUE (client_name)
);

-- Seed key for local development and testing.
-- Plain-text value: test-api-key-dev-001
-- Hash generated with: SELECT crypt('test-api-key-dev-001', gen_salt('bf', 10)) in psql (pgcrypto)
INSERT INTO api_keys (id, client_name, key_hash, active, created_at)
VALUES (
    gen_random_uuid(),
    'dev-client',
    '$2a$10$Vn979jHZzbD6wRVQokwxuOAK0xycj4MWfIS35TyNVIt9IboJfUSC6',
    TRUE,
    NOW()
);
