CREATE TABLE products (
    id          BIGSERIAL PRIMARY KEY,
    sku         VARCHAR(64)    NOT NULL UNIQUE,
    name        VARCHAR(160)   NOT NULL,
    category    VARCHAR(64)    NOT NULL,
    unit_price  NUMERIC(10, 2) NOT NULL CHECK (unit_price > 0),
    currency    CHAR(3)        NOT NULL DEFAULT 'INR',
    is_active   BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_products_category ON products(category);