package com.sreai.shop.order.domain;

import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.domain.CustomerAddress;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Entity
@Table(name = "shop_order")
public class ShopOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_no", nullable = false, length = 40, unique = true)
    private String orderNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private CustomerAccount customer;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status;

    @Column(name = "total_amount_cents", nullable = false)
    private long totalAmountCents;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "address_id", nullable = false)
    private Long addressId;

    @Column(name = "address_version", nullable = false)
    private long addressVersion;

    @Column(name = "recipient_name", nullable = false, length = 60)
    private String recipientName;

    @Column(nullable = false, length = 30)
    private String phone;

    @Column(nullable = false, length = 60)
    private String province;

    @Column(nullable = false, length = 60)
    private String city;

    @Column(nullable = false, length = 60)
    private String district;

    @Column(name = "detail_address", nullable = false, length = 240)
    private String detailAddress;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "cancel_reason", length = 30)
    private CancelReason cancelReason;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    private final List<OrderItem> items = new ArrayList<>();

    protected ShopOrder() {
    }

    public ShopOrder(String orderNo, CustomerAccount customer, CustomerAddress address,
                     long totalAmountCents, String currency, LocalDateTime expiresAt) {
        this.orderNo = orderNo;
        this.customer = customer;
        this.status = OrderStatus.PENDING_PAYMENT;
        this.totalAmountCents = totalAmountCents;
        this.currency = currency;
        this.addressId = address.getId();
        this.addressVersion = address.getVersion();
        this.recipientName = address.getRecipientName();
        this.phone = address.getPhone();
        this.province = address.getProvince();
        this.city = address.getCity();
        this.district = address.getDistrict();
        this.detailAddress = address.getDetailAddress();
        this.expiresAt = expiresAt;
    }

    public void addItem(OrderItem item) {
        items.add(item);
    }

    public void markPaid(LocalDateTime now) {
        this.status = OrderStatus.PAID;
        this.paidAt = now;
    }

    public void cancel(CancelReason reason, LocalDateTime now) {
        this.status = OrderStatus.CANCELLED;
        this.cancelReason = reason;
        this.cancelledAt = now;
    }

    public void markShipped() {
        this.status = OrderStatus.SHIPPED;
    }

    public void markCompleted() {
        this.status = OrderStatus.COMPLETED;
    }

    public void markRefunded() {
        this.status = OrderStatus.REFUNDED;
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

    public String getOrderNo() {
        return orderNo;
    }

    public CustomerAccount getCustomer() {
        return customer;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public long getTotalAmountCents() {
        return totalAmountCents;
    }

    public String getCurrency() {
        return currency;
    }

    public Long getAddressId() {
        return addressId;
    }

    public long getAddressVersion() {
        return addressVersion;
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getPhone() {
        return phone;
    }

    public String getProvince() {
        return province;
    }

    public String getCity() {
        return city;
    }

    public String getDistrict() {
        return district;
    }

    public String getDetailAddress() {
        return detailAddress;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }

    public CancelReason getCancelReason() {
        return cancelReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public List<OrderItem> getItems() {
        return Collections.unmodifiableList(items);
    }
}
