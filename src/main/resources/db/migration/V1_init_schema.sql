


CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    phone_number VARCHAR(255) NOT NULL UNIQUE,
    role VARCHAR(50) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT chk_user_role
    CHECK (role IN ('CUSTOMER', 'RESTAURANT', 'RIDER', 'ADMIN'))
);



CREATE TABLE restaurants (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE,
    restaurant_name VARCHAR(255) NOT NULL,
    address VARCHAR(255) NOT NULL,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_restaurant_user
    FOREIGN KEY (user_id) REFERENCES users(id),

    CONSTRAINT chk_restaurant_latitude
    CHECK (latitude BETWEEN -90 AND 90),

    CONSTRAINT chk_restaurant_longitude
    CHECK (longitude BETWEEN -180 AND 180)
);


CREATE TABLE riders (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL UNIQUE,
    capacity INTEGER NOT NULL DEFAULT 2,
    reserved_capacity INTEGER NOT NULL DEFAULT 0,
    online BOOLEAN NOT NULL DEFAULT FALSE,
    last_seen TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_rider_user
    FOREIGN KEY (user_id) REFERENCES users(id),

    CONSTRAINT chk_rider_capacity
    CHECK (capacity > 0),

    CONSTRAINT chk_rider_reserved_capacity
    CHECK (
        reserved_capacity >= 0
        AND reserved_capacity <= capacity
    )
);


CREATE TABLE orders (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL,
    restaurant_id UUID NOT NULL,
    rider_id UUID,

    status VARCHAR(50) NOT NULL DEFAULT 'PENDING_PAYMENT',

    total NUMERIC(12, 2) NOT NULL,
    capacity_required INTEGER NOT NULL DEFAULT 1,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_order_customer
    FOREIGN KEY (customer_id) REFERENCES users(id),

    CONSTRAINT fk_order_restaurant
    FOREIGN KEY (restaurant_id) REFERENCES restaurants(id),

    CONSTRAINT fk_order_rider
    FOREIGN KEY (rider_id) REFERENCES riders(id),

    CONSTRAINT chk_order_total
    CHECK (total >= 0),

    CONSTRAINT chk_order_capacity
    CHECK (capacity_required > 0),

    CONSTRAINT chk_order_status
    CHECK (
        status IN (
            'PENDING_PAYMENT',
            'PLACED',
            'ACCEPTED',
            'READY',
            'PICKED_UP',
            'DELIVERED',
            'CANCELLED'
        )
    )
);



CREATE TABLE order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    item_name VARCHAR(255) NOT NULL,
    quantity INTEGER NOT NULL,
    unit_price NUMERIC(12, 2) NOT NULL,
    capacity_units INTEGER NOT NULL DEFAULT 1,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_order_item_order
    FOREIGN KEY (order_id) REFERENCES orders(id),

    CONSTRAINT chk_item_quantity
    CHECK (quantity > 0),

    CONSTRAINT chk_item_price
    CHECK (unit_price >= 0),

    CONSTRAINT chk_item_capacity
    CHECK (capacity_units > 0)
);



CREATE TABLE payments (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL UNIQUE,
    amount NUMERIC(12, 2) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    provider_transaction_id VARCHAR(255),

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_payment_order
    FOREIGN KEY (order_id) REFERENCES orders(id),

    CONSTRAINT chk_payment_amount
    CHECK (amount >= 0),

    CONSTRAINT chk_payment_status
    CHECK (
        status IN ('PENDING', 'SUCCESS', 'FAILED', 'REFUNDED')
    )
);


CREATE TABLE dispatch_offers (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    rider_id UUID NOT NULL,

    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    expires_at TIMESTAMPTZ NOT NULL,
    responded_at TIMESTAMPTZ,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_offer_order
    FOREIGN KEY (order_id) REFERENCES orders(id),

    CONSTRAINT fk_offer_rider
    FOREIGN KEY (rider_id) REFERENCES riders(id),

    CONSTRAINT uk_offer_order_rider
    UNIQUE (order_id, rider_id),

    CONSTRAINT chk_offer_status
    CHECK (
        status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'EXPIRED')
    )
);



CREATE UNIQUE INDEX uq_one_accepted_offer_per_order
ON dispatch_offers(order_id)
WHERE status = 'ACCEPTED';


CREATE TABLE idempotency_records (
    id UUID PRIMARY KEY,
    customer_id UUID NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    order_id UUID NOT NULL UNIQUE,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT fk_idempotency_customer
    FOREIGN KEY (customer_id) REFERENCES users(id),

    CONSTRAINT fk_idempotency_order
    FOREIGN KEY (order_id) REFERENCES orders(id),

    CONSTRAINT uk_customer_idempotency
    UNIQUE (customer_id, idempotency_key)
);


CREATE TABLE webhook_events (
    id UUID PRIMARY KEY,
    provider_event_id VARCHAR(255) NOT NULL UNIQUE,
    processed BOOLEAN NOT NULL DEFAULT FALSE,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);


CREATE TABLE outbox_events (
    id UUID PRIMARY KEY,
    aggregate_type VARCHAR(255) NOT NULL,
    aggregate_id VARCHAR(255) NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,

    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,

    CONSTRAINT chk_outbox_status
    CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),

    CONSTRAINT chk_outbox_attempts
    CHECK (attempts >= 0)
);


CREATE INDEX idx_user_email
ON users(email);

CREATE INDEX idx_order_customer
ON orders(customer_id);

CREATE INDEX idx_order_restaurant
ON orders(restaurant_id);

CREATE INDEX idx_order_status
ON orders(status);

CREATE INDEX idx_order_rider
ON orders(rider_id);

CREATE INDEX idx_offer_order
ON dispatch_offers(order_id);

CREATE INDEX idx_offer_rider_status
ON dispatch_offers(rider_id, status);

CREATE INDEX idx_outbox_status_created
ON outbox_events(status, created_at);

CREATE INDEX idx_order_created
ON orders(created_at);
