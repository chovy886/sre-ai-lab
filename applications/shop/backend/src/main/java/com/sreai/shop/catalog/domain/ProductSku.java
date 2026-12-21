package com.sreai.shop.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "product_sku")
public class ProductSku {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "sku_code", nullable = false, length = 64, unique = true)
    private String skuCode;

    @Column(name = "spec_label", nullable = false, length = 120)
    private String specLabel;

    @Column(name = "price_cents", nullable = false)
    private long priceCents;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ProductSku() {
    }

    public ProductSku(Product product, String skuCode, String specLabel, long priceCents, boolean enabled, int sortOrder) {
        this.product = product;
        this.skuCode = skuCode;
        this.specLabel = specLabel;
        this.priceCents = priceCents;
        this.enabled = enabled;
        this.sortOrder = sortOrder;
    }

    public void changeSpec(String specLabel, long priceCents, boolean enabled, int sortOrder) {
        this.specLabel = specLabel;
        this.priceCents = priceCents;
        this.enabled = enabled;
        this.sortOrder = sortOrder;
    }

    public void disable() {
        this.enabled = false;
    }

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public String getSkuCode() {
        return skuCode;
    }

    public String getSpecLabel() {
        return specLabel;
    }

    public long getPriceCents() {
        return priceCents;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public int getSortOrder() {
        return sortOrder;
    }
}
