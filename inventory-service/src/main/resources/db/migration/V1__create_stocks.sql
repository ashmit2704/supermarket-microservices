CREATE TABLE stocks (
    id                  BIGSERIAL PRIMARY KEY,
    product_id          BIGINT NOT NULL UNIQUE,
    sku                 VARCHAR(64) NOT NULL UNIQUE,
    available_quantity  INT NOT NULL CHECK (available_quantity >= 0),
    version             INT NOT NULL DEFAULT 0,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_stocks_product_id ON stocks(product_id);