CREATE TABLE users (
                       id            BIGSERIAL PRIMARY KEY,
                       email         VARCHAR(255) UNIQUE,
                       password_hash VARCHAR(100),
                       telegram_id   BIGINT UNIQUE,
                       created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);