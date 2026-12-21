package com.sreai.shop.refund.domain;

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
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "refund_request")
public class RefundRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false, unique = true)
    private ShopOrder order;

    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RefundStatus status;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "requested_at", nullable = false)
    private LocalDateTime requestedAt;

    @Column(name = "reviewed_at")
    private LocalDateTime reviewedAt;

    @Column(name = "reviewed_by", length = 80)
    private String reviewedBy;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    @Column(name = "return_carrier", length = 60)
    private String returnCarrier;

    @Column(name = "return_tracking_no", length = 100)
    private String returnTrackingNo;

    @Column(name = "return_note", length = 240)
    private String returnNote;

    @Column(name = "return_submitted_at")
    private LocalDateTime returnSubmittedAt;

    @Column(name = "succeeded_at")
    private LocalDateTime succeededAt;

    @Version
    @Column(nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected RefundRequest() {
    }

    public RefundRequest(ShopOrder order, long amountCents, String reason, LocalDateTime requestedAt) {
        this.order = order;
        this.amountCents = amountCents;
        this.reason = reason;
        this.requestedAt = requestedAt;
        this.status = RefundStatus.REQUESTED;
    }

    public void reopen(String reason, LocalDateTime requestedAt) {
        this.status = RefundStatus.REQUESTED;
        this.reason = reason;
        this.requestedAt = requestedAt;
        this.reviewedAt = null;
        this.reviewedBy = null;
        this.reviewNote = null;
        this.returnCarrier = null;
        this.returnTrackingNo = null;
        this.returnNote = null;
        this.returnSubmittedAt = null;
        this.succeededAt = null;
    }

    public void waitForReturn(String reviewedBy, String reviewNote, LocalDateTime reviewedAt) {
        this.status = RefundStatus.WAITING_RETURN;
        this.reviewedBy = reviewedBy;
        this.reviewNote = reviewNote;
        this.reviewedAt = reviewedAt;
    }

    public void reject(String reviewedBy, String reviewNote, LocalDateTime reviewedAt) {
        this.status = RefundStatus.REJECTED;
        this.reviewedBy = reviewedBy;
        this.reviewNote = reviewNote;
        this.reviewedAt = reviewedAt;
    }

    public void submitReturn(String carrier, String trackingNo, String note, LocalDateTime submittedAt) {
        this.returnCarrier = carrier;
        this.returnTrackingNo = trackingNo;
        this.returnNote = note;
        this.returnSubmittedAt = submittedAt;
    }

    public void succeed(LocalDateTime succeededAt) {
        this.status = RefundStatus.SUCCEEDED;
        this.succeededAt = succeededAt;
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

    public Long getOrderId() {
        return order.getId();
    }

    public ShopOrder getOrder() {
        return order;
    }

    public long getAmountCents() {
        return amountCents;
    }

    public RefundStatus getStatus() {
        return status;
    }

    public String getReason() {
        return reason;
    }

    public LocalDateTime getRequestedAt() {
        return requestedAt;
    }

    public LocalDateTime getReviewedAt() {
        return reviewedAt;
    }

    public String getReviewedBy() {
        return reviewedBy;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public String getReturnCarrier() {
        return returnCarrier;
    }

    public String getReturnTrackingNo() {
        return returnTrackingNo;
    }

    public String getReturnNote() {
        return returnNote;
    }

    public LocalDateTime getReturnSubmittedAt() {
        return returnSubmittedAt;
    }

    public LocalDateTime getSucceededAt() {
        return succeededAt;
    }
}
