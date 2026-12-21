package com.sreai.shop.order.service;

import com.sreai.shop.fulfillment.domain.Shipment;
import com.sreai.shop.fulfillment.repository.ShipmentRepository;
import com.sreai.shop.order.domain.OrderItem;
import com.sreai.shop.order.domain.ShopOrder;
import com.sreai.shop.order.web.OrderDtos.OrderItemResponse;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import com.sreai.shop.order.web.OrderDtos.RefundResponse;
import com.sreai.shop.order.web.OrderDtos.ShipmentResponse;
import com.sreai.shop.refund.domain.RefundRequest;
import com.sreai.shop.refund.repository.RefundRequestRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.Instant;
import java.util.List;

@Service
public class OrderViewService {

    private final ShipmentRepository shipmentRepository;
    private final RefundRequestRepository refundRequestRepository;

    public OrderViewService(ShipmentRepository shipmentRepository,
                            RefundRequestRepository refundRequestRepository) {
        this.shipmentRepository = shipmentRepository;
        this.refundRequestRepository = refundRequestRepository;
    }

    public OrderResponse toResponse(ShopOrder order) {
        List<OrderItemResponse> items = order.getItems().stream().map(this::toItemResponse).toList();
        ShipmentResponse shipment = shipmentRepository.findByOrderId(order.getId())
                .map(this::toShipmentResponse)
                .orElse(null);
        RefundResponse refund = refundRequestRepository.findByOrderId(order.getId())
                .map(this::toRefundResponse)
                .orElse(null);
        return new OrderResponse(
                order.getId(), order.getCustomer().getId(), order.getCustomer().getUsername(),
                order.getOrderNo(), order.getStatus().name(), order.getTotalAmountCents(), order.getCurrency(),
                order.getAddressId(), order.getAddressVersion(), order.getRecipientName(), order.getPhone(),
                order.getProvince(), order.getCity(), order.getDistrict(), order.getDetailAddress(),
                toInstant(order.getExpiresAt()), toInstant(order.getPaidAt()), toInstant(order.getCancelledAt()),
                order.getCancelReason() == null ? null : order.getCancelReason().name(),
                toInstant(order.getCreatedAt()), shipment, refund, items);
    }

    public RefundResponse toRefundResponse(RefundRequest refund) {
        return new RefundResponse(
                refund.getId(),
                refund.getOrderId(),
                refund.getStatus().name(),
                refund.getAmountCents(),
                refund.getReason(),
                toInstant(refund.getRequestedAt()),
                toInstant(refund.getReviewedAt()),
                refund.getReviewedBy(),
                refund.getReviewNote(),
                refund.getReturnCarrier(),
                refund.getReturnTrackingNo(),
                refund.getReturnNote(),
                toInstant(refund.getReturnSubmittedAt()),
                toInstant(refund.getSucceededAt()));
    }

    private OrderItemResponse toItemResponse(OrderItem item) {
        return new OrderItemResponse(
                item.getSkuId(), item.getProductId(), item.getProductName(), item.getProductSlug(),
                item.getImageUrl(), item.getSkuCode(), item.getSpecLabel(), item.getUnitPriceCents(),
                item.getQuantity(), item.getLineTotalCents());
    }

    private ShipmentResponse toShipmentResponse(Shipment shipment) {
        return new ShipmentResponse(
                shipment.getId(),
                shipment.getCarrier(),
                shipment.getTrackingNo(),
                shipment.getNote(),
                shipment.getShippedBy(),
                toInstant(shipment.getShippedAt()),
                toInstant(shipment.getReceivedAt()));
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
