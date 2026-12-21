package com.sreai.shop.order.domain;

import com.sreai.shop.catalog.domain.ProductSku;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "order_item")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private ShopOrder order;

    @Column(name = "sku_id", nullable = false)
    private Long skuId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "product_name", nullable = false, length = 120)
    private String productName;

    @Column(name = "product_slug", nullable = false, length = 140)
    private String productSlug;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "sku_code", nullable = false, length = 64)
    private String skuCode;

    @Column(name = "spec_label", nullable = false, length = 120)
    private String specLabel;

    @Column(name = "unit_price_cents", nullable = false)
    private long unitPriceCents;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "line_total_cents", nullable = false)
    private long lineTotalCents;

    protected OrderItem() {
    }

    public OrderItem(ShopOrder order, ProductSku sku, int quantity) {
        this.order = order;
        this.skuId = sku.getId();
        this.productId = sku.getProduct().getId();
        this.productName = sku.getProduct().getName();
        this.productSlug = sku.getProduct().getSlug();
        this.imageUrl = sku.getProduct().getImageUrl();
        this.skuCode = sku.getSkuCode();
        this.specLabel = sku.getSpecLabel();
        this.unitPriceCents = sku.getPriceCents();
        this.quantity = quantity;
        this.lineTotalCents = Math.multiplyExact(sku.getPriceCents(), (long) quantity);
    }

    public Long getId() {
        return id;
    }

    public Long getSkuId() {
        return skuId;
    }

    public Long getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public String getProductSlug() {
        return productSlug;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public String getSkuCode() {
        return skuCode;
    }

    public String getSpecLabel() {
        return specLabel;
    }

    public long getUnitPriceCents() {
        return unitPriceCents;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getLineTotalCents() {
        return lineTotalCents;
    }
}
