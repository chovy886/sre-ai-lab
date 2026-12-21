CREATE TABLE shop_order (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_no VARCHAR(40) NOT NULL,
    customer_id BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    total_amount_cents BIGINT NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'CNY',
    address_id BIGINT NOT NULL,
    address_version BIGINT NOT NULL,
    recipient_name VARCHAR(60) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    province VARCHAR(60) NOT NULL,
    city VARCHAR(60) NOT NULL,
    district VARCHAR(60) NOT NULL,
    detail_address VARCHAR(240) NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    paid_at TIMESTAMP NULL,
    cancelled_at TIMESTAMP NULL,
    cancel_reason VARCHAR(30) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_shop_order_no UNIQUE (order_no),
    CONSTRAINT fk_shop_order_customer
        FOREIGN KEY (customer_id) REFERENCES customer_account (id) ON DELETE RESTRICT,
    CONSTRAINT chk_shop_order_total CHECK (total_amount_cents >= 0)
);

CREATE INDEX idx_shop_order_customer_time ON shop_order (customer_id, created_at, id);
CREATE INDEX idx_shop_order_status_expiry ON shop_order (status, expires_at, id);

CREATE TABLE order_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    product_id BIGINT NOT NULL,
    product_name VARCHAR(120) NOT NULL,
    product_slug VARCHAR(140) NOT NULL,
    image_url VARCHAR(500) NULL,
    sku_code VARCHAR(64) NOT NULL,
    spec_label VARCHAR(120) NOT NULL,
    unit_price_cents BIGINT NOT NULL,
    quantity INT NOT NULL,
    line_total_cents BIGINT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_order_item_order
        FOREIGN KEY (order_id) REFERENCES shop_order (id) ON DELETE RESTRICT,
    CONSTRAINT fk_order_item_sku
        FOREIGN KEY (sku_id) REFERENCES product_sku (id) ON DELETE RESTRICT,
    CONSTRAINT chk_order_item_quantity CHECK (quantity >= 1 AND quantity <= 99),
    CONSTRAINT chk_order_item_money CHECK (unit_price_cents >= 0 AND line_total_cents >= 0)
);

CREATE INDEX idx_order_item_order ON order_item (order_id, id);
CREATE INDEX idx_order_item_sku ON order_item (sku_id);

CREATE TABLE inventory_reservation (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    sku_id BIGINT NOT NULL,
    quantity INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_inventory_reservation_order_sku UNIQUE (order_id, sku_id),
    CONSTRAINT fk_inventory_reservation_order
        FOREIGN KEY (order_id) REFERENCES shop_order (id) ON DELETE RESTRICT,
    CONSTRAINT fk_inventory_reservation_sku
        FOREIGN KEY (sku_id) REFERENCES product_sku (id) ON DELETE RESTRICT,
    CONSTRAINT chk_inventory_reservation_quantity CHECK (quantity >= 1 AND quantity <= 99)
);

CREATE INDEX idx_inventory_reservation_order ON inventory_reservation (order_id, sku_id);
CREATE INDEX idx_inventory_reservation_status ON inventory_reservation (status, order_id);

CREATE TABLE payment_attempt (
    id BIGINT NOT NULL AUTO_INCREMENT,
    attempt_no VARCHAR(50) NOT NULL,
    order_id BIGINT NOT NULL,
    customer_id BIGINT NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    amount_cents BIGINT NOT NULL,
    result VARCHAR(20) NOT NULL,
    provider_reference VARCHAR(80) NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_attempt_no UNIQUE (attempt_no),
    CONSTRAINT uk_payment_customer_idempotency UNIQUE (customer_id, idempotency_key),
    CONSTRAINT fk_payment_attempt_order
        FOREIGN KEY (order_id) REFERENCES shop_order (id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_attempt_customer
        FOREIGN KEY (customer_id) REFERENCES customer_account (id) ON DELETE RESTRICT,
    CONSTRAINT chk_payment_attempt_amount CHECK (amount_cents >= 0)
);

CREATE INDEX idx_payment_attempt_order_time ON payment_attempt (order_id, created_at, id);

CREATE TABLE idempotency_record (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_scope VARCHAR(20) NOT NULL,
    actor_id VARCHAR(80) NOT NULL,
    operation VARCHAR(40) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    resource_type VARCHAR(30) NOT NULL,
    resource_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_idempotency_actor_operation_key
        UNIQUE (actor_scope, actor_id, operation, idempotency_key)
);

CREATE INDEX idx_idempotency_resource ON idempotency_record (resource_type, resource_id);

ALTER TABLE inventory_movement DROP CONSTRAINT chk_inventory_movement_available_delta;
ALTER TABLE inventory_movement
    ADD CONSTRAINT chk_inventory_movement_quantity_delta
        CHECK (available_delta <> 0 OR reserved_delta <> 0);
