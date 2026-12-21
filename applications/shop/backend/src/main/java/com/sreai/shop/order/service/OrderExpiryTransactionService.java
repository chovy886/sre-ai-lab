package com.sreai.shop.order.service;

import com.sreai.shop.audit.service.AuditService;
import com.sreai.shop.inventory.service.InventoryService;
import com.sreai.shop.order.domain.CancelReason;
import com.sreai.shop.order.domain.InventoryReservation;
import com.sreai.shop.order.domain.OrderStatus;
import com.sreai.shop.order.domain.ReservationStatus;
import com.sreai.shop.order.domain.ShopOrder;
import com.sreai.shop.order.repository.InventoryReservationRepository;
import com.sreai.shop.order.repository.ShopOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class OrderExpiryTransactionService {

    private final ShopOrderRepository orderRepository;
    private final InventoryReservationRepository reservationRepository;
    private final InventoryService inventoryService;
    private final AuditService auditService;
    private final ShopBusinessMetrics metrics;

    public OrderExpiryTransactionService(ShopOrderRepository orderRepository,
                                         InventoryReservationRepository reservationRepository,
                                         InventoryService inventoryService,
                                         AuditService auditService,
                                         ShopBusinessMetrics metrics) {
        this.orderRepository = orderRepository;
        this.reservationRepository = reservationRepository;
        this.inventoryService = inventoryService;
        this.auditService = auditService;
        this.metrics = metrics;
    }

    /**
     * Each order gets an independent transaction so one failure cannot roll back the rest of a scan batch.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireOne(Long orderId) {
        ShopOrder order = orderRepository.findForUpdateById(orderId).orElse(null);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (order == null || order.getStatus() != OrderStatus.PENDING_PAYMENT
                || now.isBefore(order.getExpiresAt())) {
            return false;
        }
        List<InventoryReservation> reservations = reservationRepository
                .findAllForUpdateByOrderIdOrderBySkuIdAsc(orderId);
        String customerId = order.getCustomer().getId().toString();
        for (InventoryReservation reservation : reservations) {
            if (reservation.getStatus() != ReservationStatus.RESERVED) {
                continue;
            }
            inventoryService.releaseReservation(
                    reservation.getSkuId(), reservation.getQuantity(),
                    "ord-" + orderId + "-release-" + reservation.getSkuId(),
                    customerId, order.getOrderNo(), "支付超时释放库存");
            reservation.release();
        }
        reservationRepository.flush();
        order.cancel(CancelReason.EXPIRED, now);
        orderRepository.saveAndFlush(order);
        auditService.record(
                "SYSTEM",
                "expiry-scheduler",
                "ORDER_EXPIRED",
                "ORDER",
                order.getId(),
                "订单 " + order.getOrderNo() + " 支付超时关闭，释放预占库存");
        metrics.orderCancelled("expired");
        metrics.paymentAttempted("expired");
        return true;
    }
}
