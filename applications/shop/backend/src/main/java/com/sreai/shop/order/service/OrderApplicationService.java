package com.sreai.shop.order.service;

import com.sreai.shop.audit.service.AuditService;
import com.sreai.shop.cart.service.CartService;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import com.sreai.shop.inventory.service.InventoryService;
import com.sreai.shop.order.domain.CancelReason;
import com.sreai.shop.order.domain.IdempotencyRecord;
import com.sreai.shop.order.domain.InventoryReservation;
import com.sreai.shop.order.domain.OrderItem;
import com.sreai.shop.order.domain.OrderStatus;
import com.sreai.shop.order.domain.ReservationStatus;
import com.sreai.shop.order.domain.ShopOrder;
import com.sreai.shop.order.repository.IdempotencyRecordRepository;
import com.sreai.shop.order.repository.InventoryReservationRepository;
import com.sreai.shop.order.repository.ShopOrderRepository;
import com.sreai.shop.order.service.CheckoutQuoteService.NormalizedLine;
import com.sreai.shop.order.service.CheckoutQuoteService.PreparedQuote;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewResponse;
import com.sreai.shop.order.web.OrderDtos.CreateOrderRequest;
import com.sreai.shop.order.web.OrderDtos.OrderPageResponse;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import com.sreai.shop.order.web.OrderDtos.PaymentRequest;
import com.sreai.shop.order.web.OrderDtos.PaymentResponse;
import com.sreai.shop.payment.domain.PaymentAttempt;
import com.sreai.shop.payment.domain.PaymentOutcome;
import com.sreai.shop.payment.domain.PaymentResult;
import com.sreai.shop.payment.repository.PaymentAttemptRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class OrderApplicationService {

    private static final String ACTOR_SCOPE = "CUSTOMER";
    private static final String CREATE_ORDER = "CREATE_ORDER";
    private static final DateTimeFormatter NUMBER_TIME =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC);

    private final ShopOrderRepository orderRepository;
    private final InventoryReservationRepository reservationRepository;
    private final IdempotencyRecordRepository idempotencyRepository;
    private final PaymentAttemptRepository paymentAttemptRepository;
    private final CustomerAccountRepository customerAccountRepository;
    private final CheckoutQuoteService quoteService;
    private final InventoryService inventoryService;
    private final CartService cartService;
    private final OrderViewService orderViewService;
    private final AuditService auditService;
    private final ShopBusinessMetrics metrics;
    private final long expirySeconds;

    public OrderApplicationService(ShopOrderRepository orderRepository,
                                   InventoryReservationRepository reservationRepository,
                                   IdempotencyRecordRepository idempotencyRepository,
                                   PaymentAttemptRepository paymentAttemptRepository,
                                   CustomerAccountRepository customerAccountRepository,
                                   CheckoutQuoteService quoteService,
                                   InventoryService inventoryService,
                                   CartService cartService,
                                   OrderViewService orderViewService,
                                   AuditService auditService,
                                   ShopBusinessMetrics metrics,
                                   @Value("${shop.order.expiry-seconds:1800}") long expirySeconds) {
        if (expirySeconds < 1) {
            throw new IllegalArgumentException("shop.order.expiry-seconds must be positive");
        }
        this.orderRepository = orderRepository;
        this.reservationRepository = reservationRepository;
        this.idempotencyRepository = idempotencyRepository;
        this.paymentAttemptRepository = paymentAttemptRepository;
        this.customerAccountRepository = customerAccountRepository;
        this.quoteService = quoteService;
        this.inventoryService = inventoryService;
        this.cartService = cartService;
        this.orderViewService = orderViewService;
        this.auditService = auditService;
        this.metrics = metrics;
        this.expirySeconds = expirySeconds;
    }

    @Transactional(readOnly = true)
    public CheckoutPreviewResponse preview(Long customerId, CheckoutPreviewRequest request) {
        List<NormalizedLine> lines = quoteService.normalizeLines(request.items());
        return quoteService.preview(customerId, request.addressId(), lines);
    }

    @Transactional
    public OrderResponse create(Long customerId, String idempotencyKey, String trafficSource,
                                CreateOrderRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        List<NormalizedLine> lines = quoteService.normalizeLines(request.items());
        String requestHash = quoteService.normalizedRequestHash(
                request.addressId(), request.expectedTotalCents(), request.quoteFingerprint(), lines);

        // Serializing all mutations by one buyer makes both idempotency keys and order/cart cleanup deterministic.
        CustomerAccount customer = lockCustomer(customerId);
        IdempotencyRecord known = idempotencyRepository
                .findByActorScopeAndActorIdAndOperationAndIdempotencyKey(
                        ACTOR_SCOPE, customerId.toString(), CREATE_ORDER, key)
                .orElse(null);
        if (known != null) {
            return replayOrder(customerId, known, requestHash);
        }

        PreparedQuote quote;
        try {
            quote = quoteService.prepare(customerId, request.addressId(), lines, true);
        } catch (ApiException ex) {
            metrics.orderRejected("invalid");
            throw ex;
        }
        if (quote.totalAmountCents() != request.expectedTotalCents()
                || !quote.fingerprint().equals(request.quoteFingerprint())) {
            metrics.orderRejected("price");
            throw ApiException.conflict("PRICE_CHANGED", "商品价格、活动或收货信息已变化，请重新确认结算");
        }
        CheckoutPreviewResponse preview = new CheckoutPreviewResponse(
                quote.address().getId(), quote.address().getVersion(), quote.lines(),
                quote.totalAmountCents(), "CNY", quote.fingerprint());
        if (preview.lines().stream().anyMatch(line -> !line.purchasable())) {
            boolean stock = preview.lines().stream()
                    .anyMatch(line -> line.availableStock() < line.quantity());
            metrics.orderRejected(stock ? "stock" : "invalid");
            metrics.reservationRejected("insufficient");
            if (stock) {
                throw ApiException.conflict("STOCK_INSUFFICIENT", "部分商品库存不足，请调整数量后重试");
            }
            throw ApiException.conflict("SKU_UNAVAILABLE", "部分商品已停用或下架");
        }

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        ShopOrder order = new ShopOrder(
                newOrderNo(now), customer, quote.address(), quote.totalAmountCents(),
                "CNY", now.plusSeconds(expirySeconds));
        for (NormalizedLine line : lines) {
            order.addItem(new OrderItem(order, quote.skuById().get(line.skuId()), line.quantity()));
        }
        orderRepository.saveAndFlush(order);

        Map<Long, Integer> purchased = new LinkedHashMap<>();
        for (NormalizedLine line : lines) {
            int quantity = line.quantity();
            reservationRepository.save(new InventoryReservation(order, line.skuId(), quantity));
            inventoryService.reserve(
                    line.skuId(), quantity, "ord-" + order.getId() + "-reserve-" + line.skuId(),
                    customerId.toString(), order.getOrderNo());
            purchased.put(line.skuId(), quantity);
        }
        reservationRepository.flush();
        cartService.clearPurchasedItems(customerId, purchased);
        idempotencyRepository.saveAndFlush(new IdempotencyRecord(
                ACTOR_SCOPE, customerId.toString(), CREATE_ORDER, key, requestHash,
                "ORDER", order.getId()));
        auditService.record(
                "CUSTOMER",
                customerId.toString(),
                "ORDER_CREATED",
                "ORDER",
                order.getId(),
                "订单 " + order.getOrderNo() + " 创建，总额 " + order.getTotalAmountCents()
                        + " 分，商品 " + order.getItems().size() + " 项");

        metrics.orderCreated(trafficSource);
        metrics.reservationSucceeded();
        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderPageResponse list(Long customerId, int page, int size) {
        PageRequest pageable = pageRequest(page, size);
        Page<ShopOrder> orders = orderRepository
                .findByCustomerIdOrderByCreatedAtDescIdDesc(customerId, pageable);
        return toPage(orders);
    }

    @Transactional(readOnly = true)
    public OrderResponse get(Long customerId, Long orderId) {
        ShopOrder order = orderRepository.findDetailByIdAndCustomerId(orderId, customerId)
                .orElseThrow(OrderApplicationService::orderNotFound);
        return toResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderPageResponse adminList(int page, int size) {
        return toPage(orderRepository.findAllByOrderByCreatedAtDescIdDesc(pageRequest(page, size)));
    }

    @Transactional(readOnly = true)
    public OrderResponse adminGet(Long orderId) {
        ShopOrder order = orderRepository.findDetailById(orderId)
                .orElseThrow(OrderApplicationService::orderNotFound);
        return toResponse(order);
    }

    @Transactional
    public OrderResponse cancel(Long customerId, Long orderId) {
        lockCustomer(customerId);
        ShopOrder order = orderRepository.findForUpdateByIdAndCustomerId(orderId, customerId)
                .orElseThrow(OrderApplicationService::orderNotFound);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return toResponse(order);
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE", "只有待支付订单可以取消");
        }
        releaseReservations(order, CancelReason.BUYER);
        order.cancel(CancelReason.BUYER, LocalDateTime.now(ZoneOffset.UTC));
        orderRepository.saveAndFlush(order);
        auditService.record(
                "CUSTOMER",
                customerId.toString(),
                "ORDER_CANCELLED",
                "ORDER",
                order.getId(),
                "买家取消订单 " + order.getOrderNo() + "，释放预占库存");
        metrics.orderCancelled("buyer");
        return toResponse(order);
    }

    @Transactional
    public PaymentResponse pay(Long customerId, Long orderId, String idempotencyKey, PaymentRequest request) {
        String key = requireIdempotencyKey(idempotencyKey);
        String reference = normalizeReference(request.providerReference());
        String requestHash = quoteService.paymentRequestHash(orderId, request.outcome().name(), reference);

        lockCustomer(customerId);
        PaymentAttempt known = paymentAttemptRepository
                .findByCustomerIdAndIdempotencyKey(customerId, key)
                .orElse(null);
        if (known != null) {
            if (!known.getRequestHash().equals(requestHash)) {
                throw ApiException.conflict("PAYMENT_IDEMPOTENCY_CONFLICT", "支付幂等键已被另一笔支付请求使用");
            }
            ShopOrder replayOrder = orderRepository.findDetailByIdAndCustomerId(orderId, customerId)
                    .orElseThrow(OrderApplicationService::orderNotFound);
            return toPaymentResponse(replayOrder, known);
        }

        ShopOrder order = orderRepository.findForUpdateByIdAndCustomerId(orderId, customerId)
                .orElseThrow(OrderApplicationService::orderNotFound);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (order.getStatus() == OrderStatus.CANCELLED && order.getCancelReason() == CancelReason.EXPIRED) {
            metrics.paymentAttempted("expired");
            throw ApiException.conflict("ORDER_EXPIRED", "订单已超过支付期限");
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw ApiException.conflict("ORDER_NOT_PAYABLE", "该订单当前状态不能发起支付");
        }
        if (!now.isBefore(order.getExpiresAt())) {
            metrics.paymentAttempted("expired");
            throw ApiException.conflict("ORDER_EXPIRED", "订单已超过支付期限，请等待库存自动释放后重新下单");
        }

        PaymentResult result = request.outcome() == PaymentOutcome.SUCCESS
                ? PaymentResult.SUCCESS : PaymentResult.FAILED;
        if (result == PaymentResult.SUCCESS) {
            List<InventoryReservation> reservations = reservationRepository
                    .findAllForUpdateByOrderIdOrderBySkuIdAsc(order.getId());
            for (InventoryReservation reservation : reservations) {
                ensureReserved(reservation);
                inventoryService.consumeReservation(
                        reservation.getSkuId(), reservation.getQuantity(),
                        "ord-" + order.getId() + "-consume-" + reservation.getSkuId(),
                        customerId.toString(), order.getOrderNo());
                reservation.consume();
            }
            reservationRepository.flush();
            order.markPaid(now);
            orderRepository.saveAndFlush(order);
        }

        PaymentAttempt attempt = paymentAttemptRepository.saveAndFlush(new PaymentAttempt(
                newAttemptNo(now), order, customerId, key, requestHash, order.getTotalAmountCents(),
                result, reference));
        auditService.record(
                "CUSTOMER",
                customerId.toString(),
                result == PaymentResult.SUCCESS ? "PAYMENT_SUCCEEDED" : "PAYMENT_FAILED",
                "ORDER",
                order.getId(),
                "订单 " + order.getOrderNo() + " 模拟支付"
                        + (result == PaymentResult.SUCCESS ? "成功" : "失败")
                        + "，支付流水 " + attempt.getAttemptNo() + "，金额 " + attempt.getAmountCents() + " 分");
        metrics.paymentAttempted(result.name().toLowerCase(Locale.ROOT));
        return toPaymentResponse(order, attempt);
    }

    private void releaseReservations(ShopOrder order, CancelReason reason) {
        List<InventoryReservation> reservations = reservationRepository
                .findAllForUpdateByOrderIdOrderBySkuIdAsc(order.getId());
        for (InventoryReservation reservation : reservations) {
            if (reservation.getStatus() != ReservationStatus.RESERVED) {
                continue;
            }
            inventoryService.releaseReservation(
                    reservation.getSkuId(), reservation.getQuantity(),
                    "ord-" + order.getId() + "-release-" + reservation.getSkuId(),
                    order.getCustomer().getId().toString(), order.getOrderNo(),
                    reason == CancelReason.EXPIRED ? "支付超时释放库存" : "买家取消释放库存");
            reservation.release();
        }
        reservationRepository.flush();
    }

    private void ensureReserved(InventoryReservation reservation) {
        if (reservation.getStatus() != ReservationStatus.RESERVED) {
            throw ApiException.conflict("INVENTORY_RESERVATION_MISMATCH", "订单库存预留状态异常");
        }
    }

    private CustomerAccount lockCustomer(Long customerId) {
        return customerAccountRepository.findForUpdateById(customerId)
                .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "买家账号不存在"));
    }

    private OrderResponse replayOrder(Long customerId, IdempotencyRecord known, String requestHash) {
        if (!known.getRequestHash().equals(requestHash)) {
            metrics.orderRejected("conflict");
            throw ApiException.conflict("IDEMPOTENCY_CONFLICT", "下单幂等键已被不同请求内容使用");
        }
        return orderRepository.findDetailByIdAndCustomerId(known.getResourceId(), customerId)
                .map(this::toResponse)
                .orElseThrow(() -> ApiException.conflict("IDEMPOTENCY_RESOURCE_MISSING", "幂等记录对应的订单不存在"));
    }

    private static PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("INVALID_PAGE", "page 不能小于 0，size 必须在 1 到 100 之间");
        }
        return PageRequest.of(page, size, Sort.unsorted());
    }

    private static String requireIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 128) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED", "Idempotency-Key 必须为 1 到 128 个字符");
        }
        return key;
    }

    private static String normalizeReference(String reference) {
        if (reference == null || reference.isBlank()) {
            return null;
        }
        return reference.trim();
    }

    private static String newOrderNo(LocalDateTime now) {
        return "SO" + NUMBER_TIME.format(now.toInstant(ZoneOffset.UTC))
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
    }

    private static String newAttemptNo(LocalDateTime now) {
        return "PAY" + NUMBER_TIME.format(now.toInstant(ZoneOffset.UTC))
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
    }

    private static ApiException orderNotFound() {
        return ApiException.notFound("ORDER_NOT_FOUND", "订单不存在");
    }

    private OrderPageResponse toPage(Page<ShopOrder> page) {
        return new OrderPageResponse(
                page.getContent().stream().map(this::toResponse).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    private OrderResponse toResponse(ShopOrder order) {
        return orderViewService.toResponse(order);
    }

    private PaymentResponse toPaymentResponse(ShopOrder order, PaymentAttempt attempt) {
        return new PaymentResponse(
                toResponse(order), attempt.getAttemptNo(), attempt.getResult(), attempt.getAmountCents(),
                toInstant(attempt.getCreatedAt()));
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
