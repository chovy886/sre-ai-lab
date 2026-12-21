package com.sreai.shop.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "inventory_movement")
public class InventoryMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sku_id", nullable = false)
    private Long skuId;

    @Column(name = "movement_type", nullable = false, length = 30)
    private String movementType;

    @Column(name = "available_delta", nullable = false)
    private int availableDelta;

    @Column(name = "reserved_delta", nullable = false)
    private int reservedDelta;

    @Column(name = "available_before", nullable = false)
    private int availableBefore;

    @Column(name = "available_after", nullable = false)
    private int availableAfter;

    @Column(name = "reserved_after", nullable = false)
    private int reservedAfter;

    @Column(name = "request_no", nullable = false, length = 80, unique = true)
    private String requestNo;

    @Column(name = "operator_type", nullable = false, length = 20)
    private String operatorType;

    @Column(name = "operator_id", nullable = false, length = 80)
    private String operatorId;

    @Column(nullable = false, length = 240)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected InventoryMovement() {
    }

    public InventoryMovement(Long skuId, int availableDelta, int availableBefore, int availableAfter,
                             int reservedAfter, String requestNo, String operatorId, String reason) {
        this(skuId, "ADMIN_ADJUSTMENT", availableDelta, 0, availableBefore, availableAfter, reservedAfter,
                requestNo, "ADMIN", operatorId, reason);
    }

    public InventoryMovement(Long skuId, String movementType, int availableDelta, int reservedDelta,
                             int availableBefore, int availableAfter, int reservedAfter, String requestNo,
                             String operatorType, String operatorId, String reason) {
        this.skuId = skuId;
        this.movementType = movementType;
        this.availableDelta = availableDelta;
        this.reservedDelta = reservedDelta;
        this.availableBefore = availableBefore;
        this.availableAfter = availableAfter;
        this.reservedAfter = reservedAfter;
        this.requestNo = requestNo;
        this.operatorType = operatorType;
        this.operatorId = operatorId;
        this.reason = reason;
    }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() {
        return id;
    }

    public Long getSkuId() {
        return skuId;
    }

    public String getMovementType() {
        return movementType;
    }

    public int getAvailableDelta() {
        return availableDelta;
    }

    public int getAvailableBefore() {
        return availableBefore;
    }

    public int getAvailableAfter() {
        return availableAfter;
    }

    public int getReservedAfter() {
        return reservedAfter;
    }

    public String getRequestNo() {
        return requestNo;
    }

    public String getOperatorId() {
        return operatorId;
    }

    public String getReason() {
        return reason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
