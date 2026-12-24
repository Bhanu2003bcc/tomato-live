CREATE TABLE payments (
    id         uuid PRIMARY KEY,
    order_id   uuid           NOT NULL REFERENCES orders (id),
    status     varchar(20)    NOT NULL CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'REFUNDED')),
    amount     numeric(12, 2) NOT NULL CHECK (amount > 0),
    created_at timestamptz    NOT NULL,
    updated_at timestamptz    NOT NULL,
    CONSTRAINT payments_order_unique UNIQUE (order_id)
);

-- Orders placed before this migration also need a payment.
INSERT INTO payments (id, order_id, status, amount, created_at, updated_at)
SELECT gen_random_uuid(), id, 'PENDING', total, created_at, created_at FROM orders;

-- The primary key is what makes a repeated provider event harmless.
CREATE TABLE payment_webhook_events (
    event_id    varchar(255) PRIMARY KEY,
    event_type  varchar(100) NOT NULL,
    order_id    uuid         NOT NULL REFERENCES orders (id),
    received_at timestamptz  NOT NULL
);
