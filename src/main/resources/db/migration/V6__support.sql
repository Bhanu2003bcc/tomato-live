-- How often dispatch had looked for a rider and found nobody before it made this offer. The retry row that
-- held this count is deleted once an offer exists, and without it a slow search could not be explained later.
ALTER TABLE rider_offers ADD COLUMN failed_searches integer NOT NULL DEFAULT 0 CHECK (failed_searches >= 0);

-- Lets the delay report read recent orders without scanning the whole table.
CREATE INDEX orders_created_idx ON orders (created_at);
