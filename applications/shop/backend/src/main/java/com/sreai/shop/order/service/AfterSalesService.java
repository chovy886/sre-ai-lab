package com.sreai.shop.order.service;

import com.sreai.shop.audit.service.AuditService;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import com.sreai.shop.fulfillment.domain.Shipment;
import com.sreai.shop.fulfillment.repository.ShipmentRepository;
import com.sreai.shop.inventory.service.InventoryService;
import com.sreai.shop.order.domain.IdempotencyRecord;
import com.sreai.shop.order.domain.OrderItem;
import com.sreai.shop.order.domain.OrderStatus;
import com.sreai.shop.order.domain.ShopOrder;
import com.sreai.shop.order.repository.IdempotencyRecordRepository;
import com.sreai.shop.order.repository.ShopOrderRepository;
import com.sreai.shop.order.web.AfterSalesDtos.ApproveRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.CreateRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.ReceiveReturnRequest;
import com.sreai.shop.order.web.AfterSalesDtos.RefundActionResponse;
import com.sreai.shop.order.web.AfterSalesDtos.RefundPageResponse;
import com.sreai.shop.order.web.AfterSalesDtos.RejectRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.ShipOrderRequest;
import com.sreai.shop.order.web.AfterSalesDtos.SubmitReturnRequest;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import com.sreai.shop.order.web.OrderDtos.RefundResponse;
import com.sreai.shop.refund.domain.RefundRequest;
import com.sreai.shop.refund.domain.RefundStatus;
import com.sreai.shop.refund.repository.RefundRequestRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;

@Service
public class AfterSalesService {

    private static final String CUSTOMER_SCOPE = "CUSTOMER";
    private static final String ADMIN_SCOPE = "ADMIN";
    private static final String SHIP_ORDER = "SHIP_ORDER";
    private static final String CONFIRM_RECEIPT = "CONFIRM_RECEIPT";
    private static final String REQUEST_REFUND = "REQUEST_REFUND";
    private static final String SUBMIT_RETURN = "SUBMIT_REFUND_RETURN";
    private static final String APPROVE_REFUND = "APPROVE_REFUND";
    private static final String REJECT_REFUND = "REJECT_REFUND";
    private static final String RECEIVE_RETURN = "RECEIVE_REFUND_RETURN";

    private final ShopOrderRepository orderRepository;
    private final ShipmentRepository shipmentRepository;
    private final RefundRequestRepository refundRequestRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final CustomerAccountRepository customerAccountRepository;
    private final InventoryService inventoryService;
    private final OrderViewService orderViewService;
    private final AuditService auditService;
    private final ShopBusinessMetrics metrics;

    public AfterSalesService(ShopOrderRepository orderRepository,
                             ShipmentRepository shipmentRepository,
                             RefundRequestRepository refundRequestRepository,
                             IdempotencyRecordRepository idempotencyRepository,
                             CustomerAccountRepository customerAccountRepository,
                             InventoryService inventoryService,
                             OrderViewService orderViewService,
                             AuditService auditService,
                             ShopBusinessMetrics metrics) {
        this.orderRepository = orderRepository;
        this.shipmentRepository = shipmentRepository;
        this.refundRequestRepository = refundRequestRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.customerAccountRepository = customerAccountRepository;
        this.inventoryService = inventoryService;
        this.orderViewService = orderViewService;
        this.auditService = auditService;
        this.metrics = metrics;
    }

    @Transactional
    public OrderResponse ship(String adminId, String adminUsername, Long orderId,
                              String idempotencyKey, ShipOrderRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        String carrier = request.carrier().trim();
        String trackingNo = request.trackingNo().trim();
        String note = optionalText(request.note());
        String requestHash = sha256(canonical(
                SHIP_ORDER, orderId, carrier, trackingNo, note));

        ShopOrder order = lockOrder(orderId);
        IdempotencyRecord known = findIdempotency(
                ADMIN_SCOPE, adminId, SHIP_ORDER, key);
        if (known != null) {
            verifyReplay(known, requestHash, orderId);
            return orderViewService.toResponse(order);
        }

        RefundRequest refund = refundRequestRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (refund != null && isActive(refund)) {
            throw ApiException.conflict(
                    "REFUND_IN_PROGRESS", "订单存在处理中的退款申请，暂不能发货");
        }
        if (shipmentRepository.findByOrderId(orderId).isPresent()) {
            saveIdempotency(ADMIN_SCOPE, adminId, SHIP_ORDER, key, requestHash, "ORDER", orderId);
            return orderViewService.toResponse(order);
        }
        if (order.getStatus() != OrderStatus.PAID) {
            throw ApiException.conflict("ORDER_NOT_SHIPPABLE", "只有已支付且未发货的订单可以发货");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        Shipment shipment = shipmentRepository.saveAndFlush(
                new Shipment(order, carrier, trackingNo, note, adminUsername, now));
        order.markShipped();
        orderRepository.saveAndFlush(order);
        saveIdempotency(ADMIN_SCOPE, adminId, SHIP_ORDER, key, requestHash, "ORDER", orderId);
        auditService.record(
                "ADMIN", adminId, "SHIPMENT_CREATED", "ORDER", orderId,
                "订单 " + order.getOrderNo() + " 发货，物流 " + carrier + " / " + trackingNo);
        return orderViewService.toResponse(order);
    }

    @Transactional
    public OrderResponse confirmReceipt(Long customerId, Long orderId, String idempotencyKey) {
        String key = requireIdempotencyKey(idempotencyKey);
        String requestHash = sha256(canonical(CONFIRM_RECEIPT, orderId));

        lockCustomer(customerId);
        ShopOrder order = orderRepository.findForUpdateByIdAndCustomerId(orderId, customerId)
                .orElseThrow(AfterSalesService::orderNotFound);
        IdempotencyRecord known = findIdempotency(
                CUSTOMER_SCOPE, customerId.toString(), CONFIRM_RECEIPT, key);
        if (known != null) {
            verifyReplay(known, requestHash, orderId);
            return orderViewService.toResponse(order);
        }

        RefundRequest refund = refundRequestRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (refund != null && isActive(refund)) {
            throw ApiException.conflict(
                    "REFUND_IN_PROGRESS", "订单存在处理中的退款申请，暂不能确认收货");
        }
        if (order.getStatus() == OrderStatus.COMPLETED) {
            saveIdempotency(
                    CUSTOMER_SCOPE, customerId.toString(), CONFIRM_RECEIPT, key,
                    requestHash, "ORDER", orderId);
            return orderViewService.toResponse(order);
        }
        if (order.getStatus() != OrderStatus.SHIPPED) {
            throw ApiException.conflict("ORDER_NOT_RECEIVABLE", "只有已发货订单可以确认收货");
        }
        Shipment shipment = shipmentRepository.findByOrderId(orderId)
                .orElseThrow(() -> ApiException.conflict("SHIPMENT_NOT_FOUND", "订单缺少发货记录"));
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        shipment.receive(now);
        shipmentRepository.saveAndFlush(shipment);
        order.markCompleted();
        orderRepository.saveAndFlush(order);
        saveIdempotency(
                CUSTOMER_SCOPE, customerId.toString(), CONFIRM_RECEIPT, key,
                requestHash, "ORDER", orderId);
        auditService.record(
                "CUSTOMER", customerId.toString(), "ORDER_RECEIVED", "ORDER", orderId,
                "买家确认收货，订单 " + order.getOrderNo() + " 已完成");
        return orderViewService.toResponse(order);
    }

    @Transactional
    public RefundActionResponse requestRefund(Long customerId, Long orderId, String idempotencyKey,
                                               CreateRefundRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        String reason = request.reason().trim();
        String requestHash = sha256(canonical(REQUEST_REFUND, orderId, reason));

        lockCustomer(customerId);
        ShopOrder order = orderRepository.findForUpdateByIdAndCustomerId(orderId, customerId)
                .orElseThrow(AfterSalesService::orderNotFound);
        IdempotencyRecord known = findIdempotency(
                CUSTOMER_SCOPE, customerId.toString(), REQUEST_REFUND, key);
        if (known != null) {
            verifyRefundReplay(known, requestHash, orderId);
            return refundAction(order, loadRefund(known.getResourceId()));
        }

        RefundRequest refund = refundRequestRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (refund != null && refund.getStatus() == RefundStatus.SUCCEEDED) {
            saveIdempotency(
                    CUSTOMER_SCOPE, customerId.toString(), REQUEST_REFUND, key,
                    requestHash, "REFUND", refund.getId());
            return refundAction(order, refund);
        }
        if (refund != null && isActive(refund)) {
            if (!refund.getReason().equals(reason)) {
                throw ApiException.conflict(
                        "REFUND_ALREADY_IN_PROGRESS", "订单已有处理中的退款申请，不能更改原因");
            }
            saveIdempotency(
                    CUSTOMER_SCOPE, customerId.toString(), REQUEST_REFUND, key,
                    requestHash, "REFUND", refund.getId());
            return refundAction(order, refund);
        }
        if (order.getStatus() != OrderStatus.PAID
                && order.getStatus() != OrderStatus.SHIPPED
                && order.getStatus() != OrderStatus.COMPLETED) {
            throw ApiException.conflict("ORDER_NOT_REFUNDABLE", "当前订单状态不能申请退款");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        boolean resubmitted = refund != null;
        if (resubmitted) {
            refund.reopen(reason, now);
        } else {
            refund = new RefundRequest(order, order.getTotalAmountCents(), reason, now);
        }
        refund = refundRequestRepository.saveAndFlush(refund);
        saveIdempotency(
                CUSTOMER_SCOPE, customerId.toString(), REQUEST_REFUND, key,
                requestHash, "REFUND", refund.getId());
        auditService.record(
                "CUSTOMER", customerId.toString(), "REFUND_REQUESTED", "REFUND", refund.getId(),
                (resubmitted ? "重新提交" : "申请") + "订单 " + order.getOrderNo()
                        + " 全额退款 " + refund.getAmountCents() + " 分，原因：" + reason);
        return refundAction(order, refund);
    }

    @Transactional
    public RefundActionResponse submitReturn(Long customerId, Long refundId, String idempotencyKey,
                                              SubmitReturnRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        String carrier = request.carrier().trim();
        String trackingNo = request.trackingNo().trim();
        String note = optionalText(request.note());
        String requestHash = sha256(canonical(SUBMIT_RETURN, refundId, carrier, trackingNo, note));

        lockCustomer(customerId);
        RefundRequest refund = refundRequestRepository
                .findForUpdateByIdAndCustomerId(refundId, customerId)
                .orElseThrow(AfterSalesService::refundNotFound);
        ShopOrder order = refund.getOrder();
        IdempotencyRecord known = findIdempotency(
                CUSTOMER_SCOPE, customerId.toString(), SUBMIT_RETURN, key);
        if (known != null) {
            verifyReplay(known, requestHash, refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() == RefundStatus.SUCCEEDED) {
            saveIdempotency(
                    CUSTOMER_SCOPE, customerId.toString(), SUBMIT_RETURN, key,
                    requestHash, "REFUND", refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() != RefundStatus.WAITING_RETURN) {
            throw ApiException.conflict("REFUND_NOT_WAITING_RETURN", "当前退款申请不处于待退货状态");
        }
        if (refund.getReturnSubmittedAt() != null) {
            if (Objects.equals(refund.getReturnCarrier(), carrier)
                    && Objects.equals(refund.getReturnTrackingNo(), trackingNo)
                    && Objects.equals(refund.getReturnNote(), note)) {
                saveIdempotency(
                        CUSTOMER_SCOPE, customerId.toString(), SUBMIT_RETURN, key,
                        requestHash, "REFUND", refundId);
                return refundAction(order, refund);
            }
            throw ApiException.conflict("RETURN_INFORMATION_LOCKED", "退货物流信息已提交，不能修改");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        refund.submitReturn(carrier, trackingNo, note, now);
        refundRequestRepository.saveAndFlush(refund);
        saveIdempotency(
                CUSTOMER_SCOPE, customerId.toString(), SUBMIT_RETURN, key,
                requestHash, "REFUND", refundId);
        auditService.record(
                "CUSTOMER", customerId.toString(), "REFUND_RETURN_SUBMITTED", "REFUND", refundId,
                "订单 " + order.getOrderNo() + " 已提交退货物流 " + carrier + " / " + trackingNo);
        return refundAction(order, refund);
    }

    @Transactional(readOnly = true)
    public RefundPageResponse adminList(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("INVALID_PAGE", "page 不能小于 0，size 必须在 1 到 100 之间");
        }
        Page<RefundRequest> refunds = refundRequestRepository
                .findAllByOrderByRequestedAtDescIdDesc(PageRequest.of(page, size));
        return new RefundPageResponse(
                refunds.getContent().stream().map(orderViewService::toRefundResponse).toList(),
                refunds.getNumber(),
                refunds.getSize(),
                refunds.getTotalElements(),
                refunds.getTotalPages());
    }

    @Transactional
    public RefundActionResponse approveRefund(String adminId, String adminUsername, Long refundId,
                                               String idempotencyKey, ApproveRefundRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        String note = optionalText(request.note());
        String requestHash = sha256(canonical(APPROVE_REFUND, refundId, note));
        Long orderId = refundRequestRepository.findOrderIdById(refundId)
                .orElseThrow(AfterSalesService::refundNotFound);
        ShopOrder order = lockOrder(orderId);
        RefundRequest refund = refundRequestRepository.findForUpdateById(refundId)
                .orElseThrow(AfterSalesService::refundNotFound);
        IdempotencyRecord known = findIdempotency(
                ADMIN_SCOPE, adminId, APPROVE_REFUND, key);
        if (known != null) {
            verifyReplay(known, requestHash, refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() == RefundStatus.SUCCEEDED
                || refund.getStatus() == RefundStatus.WAITING_RETURN) {
            saveIdempotency(
                    ADMIN_SCOPE, adminId, APPROVE_REFUND, key,
                    requestHash, "REFUND", refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() == RefundStatus.REJECTED) {
            throw ApiException.conflict("REFUND_ALREADY_REJECTED", "已驳回的退款申请需由买家重新提交");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (order.getStatus() == OrderStatus.PAID) {
            restockOrder(order, adminUsername);
            refund.succeed(now);
            order.markRefunded();
            refundRequestRepository.saveAndFlush(refund);
            orderRepository.saveAndFlush(order);
            metrics.refundCompleted("before_shipment");
            auditService.record(
                    "ADMIN", adminId, "REFUND_APPROVED", "REFUND", refundId,
                    "订单 " + order.getOrderNo() + " 未发货退款审核通过");
            auditService.record(
                    "ADMIN", adminId, "REFUND_COMPLETED", "REFUND", refundId,
                    "订单 " + order.getOrderNo() + " 全额退款完成并回补可售库存");
        } else if (order.getStatus() == OrderStatus.SHIPPED
                || order.getStatus() == OrderStatus.COMPLETED) {
            refund.waitForReturn(adminUsername, note, now);
            refundRequestRepository.saveAndFlush(refund);
            auditService.record(
                    "ADMIN", adminId, "REFUND_APPROVED", "REFUND", refundId,
                    "订单 " + order.getOrderNo() + " 退款审核通过，等待买家退回商品");
        } else {
            throw ApiException.conflict("REFUND_NOT_APPROVABLE", "当前订单状态不能审核退款");
        }
        saveIdempotency(
                ADMIN_SCOPE, adminId, APPROVE_REFUND, key,
                requestHash, "REFUND", refundId);
        return refundAction(order, refund);
    }

    @Transactional
    public RefundActionResponse rejectRefund(String adminId, String adminUsername, Long refundId,
                                              String idempotencyKey, RejectRefundRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        String note = request.note().trim();
        String requestHash = sha256(canonical(REJECT_REFUND, refundId, note));
        Long orderId = refundRequestRepository.findOrderIdById(refundId)
                .orElseThrow(AfterSalesService::refundNotFound);
        ShopOrder order = lockOrder(orderId);
        RefundRequest refund = refundRequestRepository.findForUpdateById(refundId)
                .orElseThrow(AfterSalesService::refundNotFound);
        IdempotencyRecord known = findIdempotency(
                ADMIN_SCOPE, adminId, REJECT_REFUND, key);
        if (known != null) {
            verifyReplay(known, requestHash, refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() == RefundStatus.REJECTED) {
            saveIdempotency(
                    ADMIN_SCOPE, adminId, REJECT_REFUND, key,
                    requestHash, "REFUND", refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() == RefundStatus.SUCCEEDED) {
            throw ApiException.conflict("REFUND_ALREADY_SUCCEEDED", "已完成的退款不能再驳回");
        }
        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw ApiException.conflict(
                    "REFUND_NOT_REJECTABLE", "退款审核已通过，不能直接驳回");
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        refund.reject(adminUsername, note, now);
        refundRequestRepository.saveAndFlush(refund);
        saveIdempotency(
                ADMIN_SCOPE, adminId, REJECT_REFUND, key,
                requestHash, "REFUND", refundId);
        auditService.record(
                "ADMIN", adminId, "REFUND_REJECTED", "REFUND", refundId,
                "订单 " + order.getOrderNo() + " 退款申请被驳回，原因：" + note);
        return refundAction(order, refund);
    }

    @Transactional
    public RefundActionResponse receiveReturn(String adminId, String adminUsername, Long refundId,
                                               String idempotencyKey, ReceiveReturnRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        String note = optionalText(request.note());
        String requestHash = sha256(canonical(RECEIVE_RETURN, refundId, note));
        Long orderId = refundRequestRepository.findOrderIdById(refundId)
                .orElseThrow(AfterSalesService::refundNotFound);
        ShopOrder order = lockOrder(orderId);
        RefundRequest refund = refundRequestRepository.findForUpdateById(refundId)
                .orElseThrow(AfterSalesService::refundNotFound);
        IdempotencyRecord known = findIdempotency(
                ADMIN_SCOPE, adminId, RECEIVE_RETURN, key);
        if (known != null) {
            verifyReplay(known, requestHash, refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() == RefundStatus.SUCCEEDED) {
            saveIdempotency(
                    ADMIN_SCOPE, adminId, RECEIVE_RETURN, key,
                    requestHash, "REFUND", refundId);
            return refundAction(order, refund);
        }
        if (refund.getStatus() != RefundStatus.WAITING_RETURN
                || refund.getReturnSubmittedAt() == null) {
            throw ApiException.conflict("RETURN_NOT_SUBMITTED", "买家尚未提交退货物流，不能确认入库");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        restockOrder(order, adminUsername);
        refund.succeed(now);
        order.markRefunded();
        refundRequestRepository.saveAndFlush(refund);
        orderRepository.saveAndFlush(order);
        metrics.refundCompleted("returned");
        saveIdempotency(
                ADMIN_SCOPE, adminId, RECEIVE_RETURN, key,
                requestHash, "REFUND", refundId);
        auditService.record(
                "ADMIN", adminId, "REFUND_RETURN_RECEIVED", "REFUND", refundId,
                "订单 " + order.getOrderNo() + " 退货已确认入库"
                        + (note == null ? "" : "，备注：" + note));
        auditService.record(
                "ADMIN", adminId, "REFUND_COMPLETED", "REFUND", refundId,
                "订单 " + order.getOrderNo() + " 全额退款完成并回补可售库存");
        return refundAction(order, refund);
    }

    private void restockOrder(ShopOrder order, String operatorId) {
        order.getItems().stream()
                .sorted(Comparator.comparing(OrderItem::getSkuId))
                .forEach(item -> inventoryService.restockRefund(
                        item.getSkuId(),
                        item.getQuantity(),
                        "ord-" + order.getId() + "-refund-restock-" + item.getSkuId(),
                        operatorId,
                        order.getOrderNo()));
    }

    private CustomerAccount lockCustomer(Long customerId) {
        return customerAccountRepository.findForUpdateById(customerId)
                .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "买家账号不存在"));
    }

    private ShopOrder lockOrder(Long orderId) {
        return orderRepository.findForUpdateById(orderId)
                .orElseThrow(AfterSalesService::orderNotFound);
    }

    private RefundRequest loadRefund(Long refundId) {
        return refundRequestRepository.findById(refundId)
                .orElseThrow(AfterSalesService::refundNotFound);
    }

    private IdempotencyRecord findIdempotency(String scope, String actorId,
                                               String operation, String key) {
        return idempotencyRepository.findForUpdate(scope, actorId, operation, key).orElse(null);
    }

    private void saveIdempotency(String scope, String actorId, String operation, String key,
                                 String requestHash, String resourceType, Long resourceId) {
        idempotencyRepository.saveAndFlush(new IdempotencyRecord(
                scope, actorId, operation, key, requestHash, resourceType, resourceId));
    }

    private void verifyReplay(IdempotencyRecord known, String requestHash, Long expectedResourceId) {
        if (!known.getRequestHash().equals(requestHash) || !expectedResourceId.equals(known.getResourceId())) {
            throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "幂等键已被另一项操作或不同参数使用");
        }
    }

    private void verifyRefundReplay(IdempotencyRecord known, String requestHash, Long expectedOrderId) {
        if (!known.getRequestHash().equals(requestHash) || known.getResourceId() == null) {
            throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "幂等键已被另一项操作或不同参数使用");
        }
        RefundRequest refund = loadRefund(known.getResourceId());
        if (!expectedOrderId.equals(refund.getOrderId())) {
            throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "幂等键已被另一项操作或不同参数使用");
        }
    }

    private RefundActionResponse refundAction(ShopOrder order, RefundRequest refund) {
        RefundResponse response = orderViewService.toRefundResponse(refund);
        return new RefundActionResponse(orderViewService.toResponse(order), response);
    }

    private static boolean isActive(RefundRequest refund) {
        return refund.getStatus() == RefundStatus.REQUESTED
                || refund.getStatus() == RefundStatus.WAITING_RETURN;
    }

    private static String requireIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 128) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key 必须为 1 到 128 个字符");
        }
        return key;
    }

    private static String optionalText(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String canonical(Object... values) {
        StringBuilder builder = new StringBuilder();
        for (Object value : values) {
            if (!builder.isEmpty()) {
                builder.append('|');
            }
            builder.append(value == null ? "" : value.toString());
        }
        return builder.toString();
    }

    private static String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private static ApiException orderNotFound() {
        return ApiException.notFound("ORDER_NOT_FOUND", "订单不存在");
    }

    private static ApiException refundNotFound() {
        return ApiException.notFound("REFUND_NOT_FOUND", "退款申请不存在");
    }
}
