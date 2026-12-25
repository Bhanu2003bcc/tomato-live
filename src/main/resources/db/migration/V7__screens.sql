-- Lists in the web app show one person's newest orders first.
CREATE INDEX orders_by_customer ON orders (customer_id, created_at DESC, id DESC);
CREATE INDEX orders_by_restaurant ON orders (restaurant_id, created_at DESC, id DESC);
CREATE INDEX rider_assignments_by_rider ON rider_assignments (rider_id);

-- Removed dishes stay in the table, because past orders point at them.
ALTER TABLE menu_items ADD COLUMN removed_at timestamptz;
