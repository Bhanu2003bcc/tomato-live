CREATE TABLE orders (
    id              uuid PRIMARY KEY,
    customer_id     uuid             NOT NULL REFERENCES users (id),
    restaurant_id   uuid             NOT NULL REFERENCES restaurants (id),
    status          varchar(20)      NOT NULL
        CHECK (status IN ('PLACED', 'ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED', 'CANCELLED')),
    total           numeric(12, 2)   NOT NULL CHECK (total > 0),
    delivery_lat    double precision NOT NULL CHECK (delivery_lat BETWEEN -90 AND 90),
    delivery_lng    double precision NOT NULL CHECK (delivery_lng BETWEEN -180 AND 180),
    idempotency_key varchar(255),
    request_hash    char(64)         NOT NULL,
    created_at      timestamptz      NOT NULL,
    updated_at      timestamptz      NOT NULL,
    -- Orders sent without a key hold NULL, which never conflicts.
    CONSTRAINT orders_idempotency_unique UNIQUE (customer_id, idempotency_key)
);

-- Name and price are copied, so later menu changes do not alter past orders.
CREATE TABLE order_items (
    id           uuid PRIMARY KEY,
    order_id     uuid           NOT NULL REFERENCES orders (id),
    menu_item_id uuid           NOT NULL REFERENCES menu_items (id),
    name         varchar(100)   NOT NULL,
    unit_price   numeric(10, 2) NOT NULL CHECK (unit_price > 0),
    quantity     integer        NOT NULL CHECK (quantity > 0)
);
CREATE INDEX order_items_order_idx ON order_items (order_id);

CREATE TABLE order_status_history (
    id          uuid PRIMARY KEY,
    order_id    uuid        NOT NULL REFERENCES orders (id),
    from_status varchar(20),
    to_status   varchar(20) NOT NULL,
    actor_id    uuid        NOT NULL REFERENCES users (id),
    changed_at  timestamptz NOT NULL
);
CREATE INDEX order_status_history_order_idx ON order_status_history (order_id, changed_at);

-- Events are written in the same transaction as the change they describe.
-- Phase 5 adds the publisher that sends them to RabbitMQ.
CREATE TABLE outbox_events (
    id             uuid PRIMARY KEY,
    aggregate_id   uuid        NOT NULL,
    event_type     varchar(50) NOT NULL,
    version        integer     NOT NULL,
    payload        jsonb       NOT NULL,
    correlation_id varchar(64),
    created_at     timestamptz NOT NULL,
    published_at   timestamptz
);
CREATE INDEX outbox_events_unpublished_idx ON outbox_events (created_at) WHERE published_at IS NULL;
