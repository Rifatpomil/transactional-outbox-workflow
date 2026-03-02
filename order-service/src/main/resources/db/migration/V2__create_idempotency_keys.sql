-- Idempotency keys — stores caller-supplied keys to prevent duplicate order creation.
-- TTL cleanup (not implemented here) should delete rows older than the agreed key window (e.g. 24 h).
CREATE TABLE idempotency_keys (
    key          VARCHAR(255) PRIMARY KEY,
    request_hash VARCHAR(64)  NOT NULL,     -- SHA-256 hex of the request body
    order_id     UUID         NOT NULL REFERENCES orders(id),
    created_at   TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_idempotency_keys_order_id  ON idempotency_keys (order_id);
CREATE INDEX idx_idempotency_keys_created_at ON idempotency_keys (created_at DESC);
