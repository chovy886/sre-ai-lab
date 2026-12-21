package com.sreai.shop.fulfillment.domain;

import com.sreai.shop.order.domain.ShopOrder;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "shipment")
public class Shipment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private ShopOrder order;

    @Column(nullable = false, length = 60)
    private String carrier;

    @Column(name = "tracking_no", nullable = false, length = 100)
    private String trackingNo;

    @Column(length = 240)
    private String note;

    @Column(name = "shipped_by", nullable = false, length = 80)
    private String shippedBy;

    @Column(name = "shipped_at", nullable = false)
    private LocalDateTime shippedAt;

    @Column(name = "received_at")
    private LocalDateTime receivedAt;

    protected Shipment() {
    }

    public Shipment(ShopOrder order, String carrier, String trackingNo, String note,
                    String shippedBy, LocalDateTime shippedAt) {
        this.order = order;
        this.carrier = carrier;
        this.trackingNo = trackingNo;
        this.note = note;
        this.shippedBy = shippedBy;
        this.shippedAt = shippedAt;
    }

    public void receive(LocalDateTime receivedAt) {
        if (this.receivedAt == null) {
            this.receivedAt = receivedAt;
        }
    }

    public Long getId() {
        return id;
    }

    public Long getOrderId() {
        return order.getId();
    }

    public String getCarrier() {
        return carrier;
    }

    public String getTrackingNo() {
        return trackingNo;
    }

    public String getNote() {
        return note;
    }

    public String getShippedBy() {
        return shippedBy;
    }

    public LocalDateTime getShippedAt() {
        return shippedAt;
    }

    public LocalDateTime getReceivedAt() {
        return receivedAt;
    }
}
