-- Orders table
CREATE TABLE orders (
    id          UUID PRIMARY KEY,
    tenant_id   VARCHAR(255) NOT NULL,
    status      VARCHAR(20)  NOT NULL,
    total_amount NUMERIC(19, 4) NOT NULL,
    currency    VARCHAR(3)   NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_orders_tenant_id ON orders (tenant_id);
CREATE INDEX idx_orders_status    ON orders (status);
CREATE INDEX idx_orders_created_at ON orders (created_at DESC);

-- Order items table
CREATE TABLE order_items (
    id          UUID PRIMARY KEY,
    order_id    UUID         NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    sku         VARCHAR(255) NOT NULL,
    qty         INT          NOT NULL CHECK (qty > 0),
    unit_price  NUMERIC(19, 4) NOT NULL CHECK (unit_price > 0)
);

CREATE INDEX idx_order_items_order_id ON order_items (order_id);
