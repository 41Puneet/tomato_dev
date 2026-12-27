CREATE TABLE menu_items (
    id UUID PRIMARY KEY,
    restaurant_id UUID NOT NULL REFERENCES restaurants(id),

    name VARCHAR(150) NOT NULL,
    price NUMERIC(12, 2) NOT NULL,
    capacity_units INTEGER NOT NULL DEFAULT 1,
    active BOOLEAN NOT NULL DEFAULT TRUE,

    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,

    CONSTRAINT chk_menu_item_price CHECK (price >= 0),
    CONSTRAINT chk_menu_item_capacity CHECK (capacity_units > 0)
);

CREATE INDEX idx_menu_items_restaurant
ON menu_items(restaurant_id);

CREATE INDEX idx_menu_items_active
ON menu_items(restaurant_id, active);
