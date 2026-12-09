CREATE TABLE cart_checkout_locks (
    customer_id VARCHAR(64) PRIMARY KEY
);

ALTER TABLE orders ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'COMPLETED'
    CHECK (status IN ('PENDING', 'COMPLETED', 'REJECTED'));
ALTER TABLE orders ALTER COLUMN status DROP DEFAULT;

CREATE UNIQUE INDEX uq_orders_pending_customer ON orders (customer_id) WHERE status = 'PENDING';

ALTER TABLE order_items ADD COLUMN product_name VARCHAR(160);
UPDATE order_items SET product_name = sku;
ALTER TABLE order_items ALTER COLUMN product_name SET NOT NULL;
