-- reserved: pending offers. active: accepted deliveries. The check is the last line of defence
-- against overbooking; the application also uses conditional updates.
ALTER TABLE riders
    ADD COLUMN reserved integer NOT NULL DEFAULT 0 CHECK (reserved >= 0),
    ADD COLUMN active   integer NOT NULL DEFAULT 0 CHECK (active >= 0),
    ADD CONSTRAINT riders_within_capacity CHECK (active + reserved <= capacity);

CREATE TABLE rider_offers (
    id              uuid PRIMARY KEY,
    order_id        uuid             NOT NULL REFERENCES orders (id),
    rider_id        uuid             NOT NULL REFERENCES riders (id),
    status          varchar(20)      NOT NULL
        CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'EXPIRED', 'CANCELLED')),
    distance_meters double precision NOT NULL,
    created_at      timestamptz      NOT NULL,
    expires_at      timestamptz      NOT NULL,
    resolved_at     timestamptz
);
CREATE UNIQUE INDEX rider_offers_one_pending_per_order ON rider_offers (order_id) WHERE status = 'PENDING';
CREATE INDEX rider_offers_pending_by_rider ON rider_offers (rider_id) WHERE status = 'PENDING';
CREATE INDEX rider_offers_pending_by_expiry ON rider_offers (expires_at) WHERE status = 'PENDING';
CREATE INDEX rider_offers_by_order ON rider_offers (order_id);

CREATE TABLE rider_assignments (
    id         uuid PRIMARY KEY,
    order_id   uuid        NOT NULL REFERENCES orders (id),
    rider_id   uuid        NOT NULL REFERENCES riders (id),
    offer_id   uuid        NOT NULL UNIQUE REFERENCES rider_offers (id),
    status     varchar(20) NOT NULL CHECK (status IN ('ACTIVE', 'COMPLETED', 'CANCELLED')),
    created_at timestamptz NOT NULL,
    ended_at   timestamptz
);
CREATE UNIQUE INDEX rider_assignments_one_active_per_order ON rider_assignments (order_id) WHERE status = 'ACTIVE';
CREATE INDEX rider_assignments_by_order ON rider_assignments (order_id);
CREATE INDEX rider_assignments_active_by_rider ON rider_assignments (rider_id) WHERE status = 'ACTIVE';

-- READY orders waiting to be tried again because no rider was available.
CREATE TABLE dispatch_retries (
    order_id        uuid PRIMARY KEY REFERENCES orders (id),
    attempts        integer     NOT NULL,
    next_attempt_at timestamptz NOT NULL
);
CREATE INDEX dispatch_retries_due_idx ON dispatch_retries (next_attempt_at);

CREATE INDEX orders_ready_idx ON orders (updated_at) WHERE status = 'READY';

-- A publisher claims events for a short time. If it crashes, the claim runs out and another takes over.
ALTER TABLE outbox_events ADD COLUMN claimed_until timestamptz;
