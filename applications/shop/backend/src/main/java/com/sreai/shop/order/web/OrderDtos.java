package com.sreai.shop.order.web;

import com.sreai.shop.payment.domain.PaymentOutcome;
import com.sreai.shop.payment.domain.PaymentResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {
    }

    public record CheckoutItemRequest(
            @NotNull(message = "必须选择商品规格") Long skuId,
            @NotNull(message = "数量不能为空")
            @Min(value = 1, message = "数量至少为 1")
            @Max(value = 99, message = "单个规格数量不能超过 99")
            Integer quantity) {
    }

    public record CheckoutPreviewRequest(
            @NotNull(message = "必须选择收货地址") Long addressId,
            @Valid
            @NotEmpty(message = "结算商品不能为空")
            @Size(max = 50, message = "单笔订单最多包含 50 个规格")
            List<CheckoutItemRequest> items) {
    }

    public record CreateOrderRequest(
            @NotNull(message = "必须选择收货地址") Long addressId,
            @Valid
            @NotEmpty(message = "结算商品不能为空")
            @Size(max = 50, message = "单笔订单最多包含 50 个规格")
            List<CheckoutItemRequest> items,
            @NotNull(message = "必须携带确认总额")
            @PositiveOrZero(message = "订单总额不能为负数")
            Long expectedTotalCents,
            @NotBlank(message = "必须携带报价指纹")
            @Size(min = 64, max = 64, message = "报价指纹格式不正确")
            String quoteFingerprint) {
    }

    public record CheckoutLineResponse(
            Long skuId,
            Long productId,
            String productName,
            String productSlug,
            String imageUrl,
            String skuCode,
            String specLabel,
            long unitPriceCents,
            int quantity,
            long lineTotalCents,
            int availableStock,
            boolean purchasable) {
    }

    public record CheckoutPreviewResponse(
            Long addressId,
            long addressVersion,
            List<CheckoutLineResponse> lines,
            long totalAmountCents,
            String currency,
            String quoteFingerprint) {
    }

    public record OrderItemResponse(
            Long skuId,
            Long productId,
            String productName,
            String productSlug,
            String imageUrl,
            String skuCode,
            String specLabel,
            long unitPriceCents,
            int quantity,
            long lineTotalCents) {
    }

    public record ShipmentResponse(
            long id,
            String carrier,
            String trackingNo,
            String note,
            String shippedBy,
            Instant shippedAt,
            Instant receivedAt) {
    }

    public record RefundResponse(
            long id,
            long orderId,
            String status,
            long amountCents,
            String reason,
            Instant requestedAt,
            Instant reviewedAt,
            String reviewedBy,
            String reviewNote,
            String returnCarrier,
            String returnTrackingNo,
            String returnNote,
            Instant returnSubmittedAt,
            Instant succeededAt) {
    }

    public record OrderResponse(
            Long id,
            Long customerId,
            String customerUsername,
            String orderNo,
            String status,
            long totalAmountCents,
            String currency,
            Long addressId,
            long addressVersion,
            String recipientName,
            String phone,
            String province,
            String city,
            String district,
            String detailAddress,
            Instant expiresAt,
            Instant paidAt,
            Instant cancelledAt,
            String cancelReason,
            Instant createdAt,
            ShipmentResponse shipment,
            RefundResponse refund,
            List<OrderItemResponse> items) {
    }

    public record OrderPageResponse(
            List<OrderResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }

    public record PaymentRequest(
            @NotNull(message = "必须选择模拟支付结果") PaymentOutcome outcome,
            @Size(max = 80, message = "支付渠道引用不超过 80 个字符") String providerReference) {
    }

    public record PaymentResponse(
            OrderResponse order,
            String attemptNo,
            PaymentResult result,
            long amountCents,
            Instant createdAt) {
    }
}
