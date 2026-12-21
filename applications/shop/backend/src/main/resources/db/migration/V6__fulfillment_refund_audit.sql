CREATE TABLE shipment (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    carrier VARCHAR(60) NOT NULL,
    tracking_no VARCHAR(100) NOT NULL,
    note VARCHAR(240) NULL,
    shipped_by VARCHAR(80) NOT NULL,
    shipped_at TIMESTAMP NOT NULL,
    received_at TIMESTAMP NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_shipment_order UNIQUE (order_id),
    CONSTRAINT fk_shipment_order
        FOREIGN KEY (order_id) REFERENCES shop_order (id) ON DELETE RESTRICT
);

CREATE INDEX idx_shipment_received ON shipment (received_at, order_id);

CREATE TABLE refund_request (
    id BIGINT NOT NULL AUTO_INCREMENT,
    order_id BIGINT NOT NULL,
    amount_cents BIGINT NOT NULL,
    status VARCHAR(30) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    requested_at TIMESTAMP NOT NULL,
    reviewed_at TIMESTAMP NULL,
    reviewed_by VARCHAR(80) NULL,
    review_note VARCHAR(500) NULL,
    return_carrier VARCHAR(60) NULL,
    return_tracking_no VARCHAR(100) NULL,
    return_note VARCHAR(240) NULL,
    return_submitted_at TIMESTAMP NULL,
    succeeded_at TIMESTAMP NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_refund_request_order UNIQUE (order_id),
    CONSTRAINT fk_refund_request_order
        FOREIGN KEY (order_id) REFERENCES shop_order (id) ON DELETE RESTRICT,
    CONSTRAINT chk_refund_request_amount CHECK (amount_cents >= 0)
);

CREATE INDEX idx_refund_request_status_time ON refund_request (status, requested_at, id);

CREATE TABLE audit_event (
    id BIGINT NOT NULL AUTO_INCREMENT,
    actor_role VARCHAR(20) NOT NULL,
    actor_id VARCHAR(80) NOT NULL,
    action VARCHAR(60) NOT NULL,
    target_type VARCHAR(30) NOT NULL,
    target_id BIGINT NOT NULL,
    request_id VARCHAR(80) NULL,
    change_summary VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE INDEX idx_audit_event_target_time ON audit_event (target_type, target_id, created_at, id);
CREATE INDEX idx_audit_event_action_time ON audit_event (action, created_at, id);
