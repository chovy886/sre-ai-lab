package com.sreai.shop.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "inventory_stock")
public class InventoryStock {

    @Id
    @Column(name = "sku_id")
    private Long skuId;

    @Column(nullable = false)
    private int available;

    @Column(nullable = false)
    private int reserved;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected InventoryStock() {
    }

    public InventoryStock(Long skuId) {
        this.skuId = skuId;
        this.available = 0;
        this.reserved = 0;
    }

    public void changeAvailable(int quantityDelta) {
        this.available = Math.addExact(this.available, quantityDelta);
    }

    public void reserve(int quantity) {
        if (quantity < 1) {
            throw new IllegalArgumentException("Reservation quantity must be positive");
        }
        if (available < quantity) {
            throw new IllegalStateException("Insufficient available stock");
        }
        available = Math.subtractExact(available, quantity);
        reserved = Math.addExact(reserved, quantity);
    }

    public void consumeReserved(int quantity) {
        if (quantity < 1 || reserved < quantity) {
            throw new IllegalStateException("Insufficient reserved stock");
        }
        reserved = Math.subtractExact(reserved, quantity);
    }

    public void releaseReserved(int quantity) {
        if (quantity < 1 || reserved < quantity) {
            throw new IllegalStateException("Insufficient reserved stock");
        }
        reserved = Math.subtractExact(reserved, quantity);
        available = Math.addExact(available, quantity);
    }

    @PrePersist
    void onCreate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public Long getSkuId() {
        return skuId;
    }

    public int getAvailable() {
        return available;
    }

    public int getReserved() {
        return reserved;
    }

    public long getVersion() {
        return version;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
