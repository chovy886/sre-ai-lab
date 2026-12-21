CREATE TABLE customer_account (
    id BIGINT NOT NULL AUTO_INCREMENT,
    username VARCHAR(80) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_customer_account_username UNIQUE (username)
);

CREATE TABLE customer_address (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    recipient_name VARCHAR(60) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    province VARCHAR(60) NOT NULL,
    city VARCHAR(60) NOT NULL,
    district VARCHAR(60) NOT NULL,
    detail_address VARCHAR(240) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT fk_customer_address_customer
        FOREIGN KEY (customer_id) REFERENCES customer_account (id) ON DELETE CASCADE
);

CREATE INDEX idx_customer_address_customer ON customer_address (customer_id);

CREATE TABLE inventory_stock (
    sku_id BIGINT NOT NULL,
    available INT NOT NULL DEFAULT 0,
    reserved INT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (sku_id),
    CONSTRAINT fk_inventory_stock_sku
        FOREIGN KEY (sku_id) REFERENCES product_sku (id) ON DELETE RESTRICT,
    CONSTRAINT chk_inventory_stock_available CHECK (available >= 0),
    CONSTRAINT chk_inventory_stock_reserved CHECK (reserved >= 0)
);

CREATE TABLE cart_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_cart_item_customer_sku UNIQUE (customer_id, sku_id),
    CONSTRAINT fk_cart_item_customer
        FOREIGN KEY (customer_id) REFERENCES customer_account (id) ON DELETE CASCADE,
    CONSTRAINT fk_cart_item_sku
        FOREIGN KEY (sku_id) REFERENCES product_sku (id) ON DELETE RESTRICT,
    CONSTRAINT chk_cart_item_quantity CHECK (quantity >= 1 AND quantity <= 99)
);

CREATE INDEX idx_cart_item_customer ON cart_item (customer_id, updated_at);
CREATE INDEX idx_cart_item_sku ON cart_item (sku_id);

CREATE TABLE inventory_movement (
    id BIGINT NOT NULL AUTO_INCREMENT,
    sku_id BIGINT NOT NULL,
    movement_type VARCHAR(30) NOT NULL,
    available_delta INT NOT NULL,
    reserved_delta INT NOT NULL DEFAULT 0,
    available_before INT NOT NULL,
    available_after INT NOT NULL,
    reserved_after INT NOT NULL DEFAULT 0,
    request_no VARCHAR(80) NOT NULL,
    operator_type VARCHAR(20) NOT NULL,
    operator_id VARCHAR(80) NOT NULL,
    reason VARCHAR(240) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_inventory_movement_request_no UNIQUE (request_no),
    CONSTRAINT fk_inventory_movement_sku
        FOREIGN KEY (sku_id) REFERENCES product_sku (id) ON DELETE RESTRICT,
    CONSTRAINT chk_inventory_movement_available_delta CHECK (available_delta <> 0),
    CONSTRAINT chk_inventory_movement_after CHECK (available_after >= 0 AND reserved_after >= 0)
);

CREATE INDEX idx_inventory_movement_sku_time ON inventory_movement (sku_id, created_at);

INSERT INTO inventory_stock (sku_id, available, reserved, version, updated_at)
SELECT id, 0, 0, 0, updated_at FROM product_sku;

ALTER TABLE product_sku DROP FOREIGN KEY fk_product_sku_product;
ALTER TABLE product_sku
    ADD CONSTRAINT fk_product_sku_product
        FOREIGN KEY (product_id) REFERENCES product (id) ON DELETE RESTRICT;
