CREATE TABLE cart_items (
    id          BIGSERIAL PRIMARY KEY,
    customer_id VARCHAR(64) NOT NULL,
    product_id  BIGINT      NOT NULL,
    quantity    INT         NOT NULL CHECK (quantity > 0),
    UNIQUE (customer_id, product_id)
);

CREATE TABLE orders (
    id              BIGSERIAL PRIMARY KEY,
    order_number    VARCHAR(32)    NOT NULL UNIQUE,
    customer_id     VARCHAR(64)    NOT NULL,
    idempotency_key VARCHAR(64)    NOT NULL UNIQUE,
    total_inr       NUMERIC(10, 2) NOT NULL,
    created_at      TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE TABLE order_items (
    id          BIGSERIAL PRIMARY KEY,
    order_id    BIGINT         NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    product_id  BIGINT         NOT NULL,
    sku         VARCHAR(64)    NOT NULL,
    quantity    INT            NOT NULL,
    unit_price  NUMERIC(10, 2) NOT NULL
);