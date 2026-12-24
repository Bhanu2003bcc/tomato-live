CREATE TABLE users (
    id            uuid PRIMARY KEY,
    email         varchar(254) NOT NULL,
    password_hash varchar(100) NOT NULL,
    name          varchar(100) NOT NULL,
    role          varchar(20)  NOT NULL CHECK (role IN ('CUSTOMER', 'RESTAURANT', 'RIDER', 'ADMIN')),
    status        varchar(20)  NOT NULL CHECK (status IN ('ACTIVE', 'DISABLED')),
    is_evaluation boolean      NOT NULL,
    created_at    timestamptz  NOT NULL,
    CONSTRAINT users_email_unique UNIQUE (email),
    CONSTRAINT users_email_lowercase CHECK (email = lower(email))
);

-- A restaurant or rider shares its ID with its user account, so the ID in a token
-- is the same ID used in URLs such as /api/riders/{id}/location.
CREATE TABLE restaurants (
    id  uuid PRIMARY KEY REFERENCES users (id),
    lat double precision NOT NULL CHECK (lat BETWEEN -90 AND 90),
    lng double precision NOT NULL CHECK (lng BETWEEN -180 AND 180)
);

CREATE TABLE menu_items (
    id            uuid PRIMARY KEY,
    restaurant_id uuid           NOT NULL REFERENCES restaurants (id),
    name          varchar(100)   NOT NULL,
    price         numeric(10, 2) NOT NULL CHECK (price > 0)
);
CREATE INDEX menu_items_restaurant_idx ON menu_items (restaurant_id);

CREATE TABLE riders (
    id       uuid PRIMARY KEY REFERENCES users (id),
    capacity integer NOT NULL CHECK (capacity > 0)
);
