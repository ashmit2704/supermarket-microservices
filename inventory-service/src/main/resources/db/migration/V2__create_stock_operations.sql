CREATE TABLE stock_operations (
    operation_id UUID PRIMARY KEY,
    request_items TEXT NOT NULL,
    outcome VARCHAR(16) NOT NULL CHECK (outcome IN ('PENDING', 'DEDUCTED', 'REJECTED'))
);
