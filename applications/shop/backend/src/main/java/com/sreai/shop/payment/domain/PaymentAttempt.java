package com.sreai.shop.payment.domain;

import com.sreai.shop.order.domain.ShopOrder;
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
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "payment_attempt")
public class PaymentAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "attempt_no", nullable = false, length = 50, unique = true)
    private String attemptNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private ShopOrder order;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentResult result;

    @Column(name = "provider_reference", length = 80)
    private String providerReference;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected PaymentAttempt() {
    }

    public PaymentAttempt(String attemptNo, ShopOrder order, Long customerId, String idempotencyKey,
                          String requestHash, long amountCents, PaymentResult result, String providerReference) {
        this.attemptNo = attemptNo;
        this.order = order;
        this.customerId = customerId;
        this.idempotencyKey = idempotencyKey;
        this.requestHash = requestHash;
        this.amountCents = amountCents;
        this.result = result;
        this.providerReference = providerReference;
    }

    @PrePersist
    void onCreate() {
        createdAt = LocalDateTime.now(ZoneOffset.UTC);
    }

    public Long getOrderId() {
        return order.getId();
    }

    public String getAttemptNo() {
        return attemptNo;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public PaymentResult getResult() {
        return result;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
