CREATE UNIQUE INDEX uq_products_normalized_sku ON products (upper(btrim(sku)));
