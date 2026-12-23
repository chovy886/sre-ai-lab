package com.sreai.shop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sreai.shop.cart.service.CartService;
import com.sreai.shop.cart.web.CartDtos.CartMutationRequest;
import com.sreai.shop.catalog.domain.Category;
import com.sreai.shop.catalog.domain.Product;
import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.repository.CategoryRepository;
import com.sreai.shop.catalog.repository.ProductRepository;
import com.sreai.shop.catalog.repository.ProductSkuRepository;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.service.CustomerAddressService;
import com.sreai.shop.customer.service.CustomerAuthService;
import com.sreai.shop.customer.web.CustomerDtos.AddressRequest;
import com.sreai.shop.inventory.domain.InventoryStock;
import com.sreai.shop.inventory.repository.InventoryMovementRepository;
import com.sreai.shop.inventory.repository.InventoryStockRepository;
import com.sreai.shop.inventory.service.InventoryService;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryAdjustmentRequest;
import com.sreai.shop.order.domain.OrderStatus;
import com.sreai.shop.order.domain.ReservationStatus;
import com.sreai.shop.order.domain.ShopOrder;
import com.sreai.shop.order.repository.InventoryReservationRepository;
import com.sreai.shop.order.repository.ShopOrderRepository;
import com.sreai.shop.order.service.OrderApplicationService;
import com.sreai.shop.order.service.OrderExpiryService;
import com.sreai.shop.order.service.OrderExpiryTransactionService;
import com.sreai.shop.order.service.InventoryReconciliationService;
import com.sreai.shop.order.service.ShopBusinessMetrics;
import com.sreai.shop.order.web.OrderDtos.CheckoutItemRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewResponse;
import com.sreai.shop.order.web.OrderDtos.CreateOrderRequest;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import com.sreai.shop.order.web.OrderDtos.PaymentRequest;
import com.sreai.shop.order.web.OrderDtos.PaymentResponse;
import com.sreai.shop.payment.domain.PaymentOutcome;
import com.sreai.shop.payment.domain.PaymentResult;
import com.sreai.shop.payment.repository.PaymentAttemptRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-order-flow;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1",
        "shop.order.expiry-seconds=3600",
        "shop.order.expiry-scan-initial-ms=3600000",
        "shop.metrics.refresh-ms=3600000"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@AutoConfigureObservability
@Sql(statements = {
        "DELETE FROM payment_attempt",
        "DELETE FROM idempotency_record",
        "DELETE FROM inventory_reservation",
        "DELETE FROM order_item",
        "DELETE FROM shop_order",
        "DELETE FROM inventory_movement",
        "DELETE FROM cart_item",
        "UPDATE inventory_stock SET available = 0, reserved = 0, version = version + 1",
        "DELETE FROM customer_address",
        "DELETE FROM customer_account"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class OrderFlowIntegrationTest {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ProductSkuRepository skuRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private InventoryStockRepository stockRepository;

    @Autowired
    private InventoryMovementRepository movementRepository;

    @Autowired
    private CustomerAuthService authService;

    @Autowired
    private CustomerAddressService addressService;

    @Autowired
    private CartService cartService;

    @Autowired
    private OrderApplicationService orderService;

    @Autowired
    private OrderExpiryTransactionService expiryService;

    @Autowired
    private OrderExpiryService expiryScanner;

    @Autowired
    private InventoryReconciliationService inventoryReconciliation;

    @Autowired
    private ShopOrderRepository orderRepository;

    @Autowired
    private InventoryReservationRepository reservationRepository;

    @Autowired
    private PaymentAttemptRepository paymentAttemptRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ShopBusinessMetrics metrics;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void createPayAndCancelAreAtomicIdempotentAndConserveInventory() throws Exception {
        Fixture fixture = fixture(10, 3);
        Long buyer = buyer("flow-buyer");
        Long otherBuyer = buyer("flow-other");
        Long address = address(buyer, "结算买家");

        cartService.addItem(buyer, new CartMutationRequest(fixture.firstSku(), 5));
        cartService.addItem(buyer, new CartMutationRequest(fixture.secondSku(), 1));
        CheckoutPreviewResponse quote = preview(buyer, address,
                List.of(new CheckoutItemRequest(fixture.firstSku(), 3),
                        new CheckoutItemRequest(fixture.secondSku(), 1)));
        assertThat(quote.totalAmountCents()).isEqualTo(3 * 12_800L + 25_900L);

        OrderResponse order = create(buyer, address, "create-order-key-1",
                List.of(new CheckoutItemRequest(fixture.firstSku(), 3),
                        new CheckoutItemRequest(fixture.secondSku(), 1)), quote);
        assertThat(order.status()).isEqualTo("PENDING_PAYMENT");
        assertThat(order.items()).hasSize(2);
        assertStock(fixture.firstSku(), 7, 3);
        assertStock(fixture.secondSku(), 2, 1);
        assertThat(cartService.getCart(buyer).items())
                .singleElement()
                .satisfies(item -> {
                    assertThat(item.skuId()).isEqualTo(fixture.firstSku());
                    assertThat(item.quantity()).isEqualTo(2);
                });

        OrderResponse replay = orderService.create(buyer, "create-order-key-1", "simulator",
                new CreateOrderRequest(address,
                        List.of(new CheckoutItemRequest(fixture.firstSku(), 3),
                                new CheckoutItemRequest(fixture.secondSku(), 1)),
                        quote.totalAmountCents(), quote.quoteFingerprint()));
        assertThat(replay.id()).isEqualTo(order.id());
        assertStock(fixture.firstSku(), 7, 3);
        assertThatThrownBy(() -> orderService.create(buyer, "create-order-key-1", "browser",
                new CreateOrderRequest(address,
                        List.of(new CheckoutItemRequest(fixture.firstSku(), 2)),
                        quote.totalAmountCents(), quote.quoteFingerprint())))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("IDEMPOTENCY_CONFLICT"));

        assertThatThrownBy(() -> orderService.get(otherBuyer, order.id()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ORDER_NOT_FOUND"));
        assertThatThrownBy(() -> orderService.pay(otherBuyer, order.id(), "foreign-pay",
                new PaymentRequest(PaymentOutcome.SUCCESS, "mock-ref-foreign")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ORDER_NOT_FOUND"));

        PaymentResponse failed = orderService.pay(buyer, order.id(), "payment-failed-key",
                new PaymentRequest(PaymentOutcome.FAILED, "mock-declined-1"));
        assertThat(failed.result()).isEqualTo(PaymentResult.FAILED);
        assertThat(failed.order().status()).isEqualTo("PENDING_PAYMENT");
        assertStock(fixture.firstSku(), 7, 3);
        PaymentResponse failedReplay = orderService.pay(buyer, order.id(), "payment-failed-key",
                new PaymentRequest(PaymentOutcome.FAILED, " mock-declined-1 "));
        assertThat(failedReplay.attemptNo()).isEqualTo(failed.attemptNo());
        assertThatThrownBy(() -> orderService.pay(buyer, order.id(), "payment-failed-key",
                new PaymentRequest(PaymentOutcome.SUCCESS, "mock-declined-1")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("PAYMENT_IDEMPOTENCY_CONFLICT"));

        PaymentResponse paid = orderService.pay(buyer, order.id(), "payment-success-key",
                new PaymentRequest(PaymentOutcome.SUCCESS, "mock-success-1"));
        assertThat(paid.result()).isEqualTo(PaymentResult.SUCCESS);
        assertThat(paid.order().status()).isEqualTo("PAID");
        assertStock(fixture.firstSku(), 7, 0);
        assertStock(fixture.secondSku(), 2, 0);
        PaymentResponse paidReplay = orderService.pay(buyer, order.id(), "payment-success-key",
                new PaymentRequest(PaymentOutcome.SUCCESS, "mock-success-1"));
        assertThat(paidReplay.attemptNo()).isEqualTo(paid.attemptNo());
        assertThat(paymentAttemptRepository.findAll()).hasSize(2);
        assertThatThrownBy(() -> orderService.cancel(buyer, order.id()))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ORDER_NOT_CANCELLABLE"));

        CheckoutPreviewResponse secondQuote = preview(buyer, address,
                List.of(new CheckoutItemRequest(fixture.secondSku(), 1)));
        OrderResponse cancelled = create(buyer, address, "create-order-key-2",
                List.of(new CheckoutItemRequest(fixture.secondSku(), 1)), secondQuote);
        assertStock(fixture.secondSku(), 1, 1);
        assertThat(orderService.cancel(buyer, cancelled.id()).status()).isEqualTo("CANCELLED");
        assertStock(fixture.secondSku(), 2, 0);
        long movements = movementRepository.count();
        assertThat(orderService.cancel(buyer, cancelled.id()).status()).isEqualTo("CANCELLED");
        assertStock(fixture.secondSku(), 2, 0);
        assertThat(movementRepository.count()).isEqualTo(movements);
        assertThat(orderService.list(buyer, 0, 20).totalElements()).isEqualTo(2);

        metrics.refreshGauges();
        Counter created = meterRegistry.get("shop.order.creations").tag("traffic_source", "browser").counter();
        assertThat(created.count()).isGreaterThanOrEqualTo(2);
        assertThat(meterRegistry.get("shop.payment.attempts").tag("result", "failed").counter().count())
                .isGreaterThanOrEqualTo(1);
        assertThat(meterRegistry.get("shop.order.cancelled").tag("reason", "buyer").counter().count())
                .isGreaterThanOrEqualTo(1);
        assertThat(meterRegistry.get("shop.orders.current").tag("status", "paid").gauge().value()).isEqualTo(1);
        assertThat(meterRegistry.get("shop.orders.current").tag("status", "cancelled").gauge().value()).isEqualTo(1);
        assertThat(meterRegistry.get("shop.inventory.reserved.units").gauge().value()).isZero();
        assertThat(meterRegistry.find("shop.order.creations").tag("traffic_source", "browser").counter())
                .isNotNull();
        assertThat(meterRegistry.find("shop.inventory.reserved.units").gauge()).isNotNull();
    }

    @Test
    void lastUnitConcurrentCheckoutAndPayCancelRaceHaveOneWinner() throws Exception {
        Fixture fixture = fixture(1, 0);
        Long buyerA = buyer("race-buyer-a");
        Long buyerB = buyer("race-buyer-b");
        Long addressA = address(buyerA, "并发买家甲");
        Long addressB = address(buyerB, "并发买家乙");
        List<CheckoutItemRequest> items = List.of(new CheckoutItemRequest(fixture.firstSku(), 1));
        CheckoutPreviewResponse quoteA = preview(buyerA, addressA, items);
        CheckoutPreviewResponse quoteB = preview(buyerB, addressB, items);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch start = new CountDownLatch(1);
            Future<Attempt> attemptA = pool.submit(() -> {
                start.await();
                return runCreate(buyerA, addressA, "race-key-a", quoteA, items);
            });
            Future<Attempt> attemptB = pool.submit(() -> {
                start.await();
                return runCreate(buyerB, addressB, "race-key-b", quoteB, items);
            });
            start.countDown();
            List<Attempt> attempts = List.of(attemptA.get(), attemptB.get());
            assertThat(attempts.stream().filter(Attempt::success).count()).isEqualTo(1);
            Attempt rejected = attempts.stream().filter(attempt -> !attempt.success()).findFirst().orElseThrow();
            assertThat(rejected.error()).isEqualTo("STOCK_INSUFFICIENT");

            Long winnerId = attempts.stream().filter(Attempt::success).findFirst().orElseThrow().orderId();
            Long winnerBuyer = orderRepository.findById(winnerId).orElseThrow().getCustomer().getId();
            assertStock(fixture.firstSku(), 0, 1);

            CountDownLatch payCancelStart = new CountDownLatch(1);
            Future<RaceResult> payment = pool.submit(() -> {
                payCancelStart.await();
                try {
                    PaymentResponse response = orderService.pay(winnerBuyer, winnerId, "race-pay-key",
                            new PaymentRequest(PaymentOutcome.SUCCESS, "mock-race"));
                    return new RaceResult("PAY", response.order().status(), null);
                } catch (ApiException ex) {
                    return new RaceResult("PAY", null, ex.code());
                }
            });
            Future<RaceResult> cancellation = pool.submit(() -> {
                payCancelStart.await();
                try {
                    OrderResponse response = orderService.cancel(winnerBuyer, winnerId);
                    return new RaceResult("CANCEL", response.status(), null);
                } catch (ApiException ex) {
                    return new RaceResult("CANCEL", null, ex.code());
                }
            });
            payCancelStart.countDown();
            List<RaceResult> race = List.of(payment.get(), cancellation.get());
            assertThat(race.stream().filter(result -> result.error() == null).count()).isEqualTo(1);
            ShopOrder terminal = orderRepository.findById(winnerId).orElseThrow();
            if (terminal.getStatus() == OrderStatus.PAID) {
                assertStock(fixture.firstSku(), 0, 0);
                assertThat(terminal.getTotalAmountCents()).isPositive();
            } else {
                assertThat(terminal.getStatus()).isEqualTo(OrderStatus.CANCELLED);
                assertStock(fixture.firstSku(), 1, 0);
            }
            assertThat(reservationRepository.findAll())
                    .allSatisfy(reservation -> assertThat(reservation.getStatus()).isIn(
                            ReservationStatus.CONSUMED, ReservationStatus.RELEASED));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void invalidStockPriceChangesAndExpiryNeverLeavePartialReservations() {
        Fixture fixture = fixture(5, 0);
        Long buyer = buyer("reject-buyer");
        Long address = address(buyer, "拒绝路径买家");
        List<CheckoutItemRequest> insufficientItems = List.of(
                new CheckoutItemRequest(fixture.firstSku(), 1),
                new CheckoutItemRequest(fixture.secondSku(), 1));
        CheckoutPreviewResponse insufficient = preview(buyer, address, insufficientItems);
        assertThat(insufficient.lines()).anyMatch(line -> !line.purchasable());
        assertThatThrownBy(() -> create(buyer, address, "insufficient-stock", insufficientItems, insufficient))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("STOCK_INSUFFICIENT"));
        assertThat(orderRepository.count()).isZero();
        assertThat(reservationRepository.count()).isZero();
        assertStock(fixture.firstSku(), 5, 0);

        ProductSku firstSku = skuRepository.findDetailById(fixture.firstSku()).orElseThrow();
        CheckoutPreviewResponse oldQuote = preview(buyer, address,
                List.of(new CheckoutItemRequest(fixture.firstSku(), 2)));
        firstSku.changeSpec(firstSku.getSpecLabel(), 13_900L, true, firstSku.getSortOrder());
        skuRepository.saveAndFlush(firstSku);
        assertThatThrownBy(() -> create(buyer, address, "price-changed",
                List.of(new CheckoutItemRequest(fixture.firstSku(), 2)), oldQuote))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("PRICE_CHANGED"));
        assertThat(orderRepository.count()).isZero();
        assertStock(fixture.firstSku(), 5, 0);

        CheckoutPreviewResponse freshQuote = preview(buyer, address,
                List.of(new CheckoutItemRequest(fixture.firstSku(), 2)));
        OrderResponse expiring = create(buyer, address, "will-expire",
                List.of(new CheckoutItemRequest(fixture.firstSku(), 2)), freshQuote);
        assertStock(fixture.firstSku(), 3, 2);
        jdbcTemplate.update("update shop_order set expires_at = ? where id = ?",
                LocalDateTime.now(ZoneOffset.UTC).minusDays(1), expiring.id());
        double expiredBefore = counterCount("shop.payment.attempts", "result", "expired");
        double successBefore = counterCount("shop.payment.attempts", "result", "success");
        double failedBefore = counterCount("shop.payment.attempts", "result", "failed");
        double expiredCancellationsBefore = counterCount("shop.order.cancelled", "reason", "expired");
        assertThatThrownBy(() -> orderService.pay(buyer, expiring.id(), "expired-before-scan",
                new PaymentRequest(PaymentOutcome.SUCCESS, "late-payment")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ORDER_EXPIRED"));
        assertThat(counterCount("shop.payment.attempts", "result", "expired")).isEqualTo(expiredBefore + 1);
        assertStock(fixture.firstSku(), 3, 2);
        assertThat(counterCount("shop.payment.attempts", "result", "success")).isEqualTo(successBefore);
        assertThat(counterCount("shop.payment.attempts", "result", "failed")).isEqualTo(failedBefore);

        assertThat(expiryService.expireOne(expiring.id())).isTrue();
        assertStock(fixture.firstSku(), 5, 0);
        assertThat(counterCount("shop.payment.attempts", "result", "expired"))
                .isEqualTo(expiredBefore + 1);
        assertThat(counterCount("shop.order.cancelled", "reason", "expired"))
                .isEqualTo(expiredCancellationsBefore + 1);
        ShopOrder expired = orderRepository.findById(expiring.id()).orElseThrow();
        assertThat(expired.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(expired.getCancelReason().name()).isEqualTo("EXPIRED");
        long movements = movementRepository.count();
        assertThat(expiryService.expireOne(expiring.id())).isFalse();
        assertThat(movementRepository.count()).isEqualTo(movements);
        assertThatThrownBy(() -> orderService.pay(buyer, expiring.id(), "expired-pay-key",
                new PaymentRequest(PaymentOutcome.SUCCESS, "late-payment")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ORDER_EXPIRED"));
        assertThat(counterCount("shop.payment.attempts", "result", "expired"))
                .isEqualTo(expiredBefore + 2);
    }

    @Test
    void automaticExpiryRecordsCancellationWithoutClaimingAPaymentAttempt() {
        Fixture fixture = fixture(5, 0);
        Long buyer = buyer("automatic-expiry-buyer");
        Long address = address(buyer, "自动关单买家");
        List<CheckoutItemRequest> items = List.of(new CheckoutItemRequest(fixture.firstSku(), 2));
        CheckoutPreviewResponse quote = preview(buyer, address, items);
        OrderResponse order = create(buyer, address, "unpaid-expiry", items, quote);
        jdbcTemplate.update("update shop_order set expires_at = ? where id = ?",
                LocalDateTime.now(ZoneOffset.UTC).minusDays(1), order.id());

        double paymentsBefore = counterCount("shop.payment.attempts", "result", "expired");
        double cancellationsBefore = counterCount("shop.order.cancelled", "reason", "expired");

        assertThat(expiryService.expireOne(order.id())).isTrue();

        assertThat(counterCount("shop.payment.attempts", "result", "expired")).isEqualTo(paymentsBefore);
        assertThat(counterCount("shop.order.cancelled", "reason", "expired"))
                .isEqualTo(cancellationsBefore + 1);
        assertStock(fixture.firstSku(), 5, 0);
    }

    @Test
    void expiryScanAndReconciliationPublishOnlyCompleteDatabaseResults() {
        Fixture fixture = fixture(5, 0);
        Long buyer = buyer("observability-buyer");
        Long address = address(buyer, "观测买家");
        List<CheckoutItemRequest> items = List.of(new CheckoutItemRequest(fixture.firstSku(), 2));
        CheckoutPreviewResponse quote = preview(buyer, address, items);
        OrderResponse order = create(buyer, address, "observability-order", items, quote);
        assertStock(fixture.firstSku(), 3, 2);

        inventoryReconciliation.reconcile();
        assertThat(meterRegistry.get("shop.inventory.reconciliation.mismatched.skus").gauge().value()).isZero();
        assertThat(meterRegistry.get("shop.inventory.reconciliation.difference.units").gauge().value()).isZero();
        double reconciledAt = meterRegistry
                .get("shop.inventory.reconciliation.last.success.timestamp").gauge().value();
        assertThat(reconciledAt).isPositive();

        jdbcTemplate.update("update inventory_stock set reserved = reserved + 1 where sku_id = ?",
                fixture.firstSku());
        inventoryReconciliation.reconcile();
        assertThat(meterRegistry.get("shop.inventory.reconciliation.mismatched.skus").gauge().value())
                .isEqualTo(1);
        assertThat(meterRegistry.get("shop.inventory.reconciliation.difference.units").gauge().value())
                .isEqualTo(1);

        jdbcTemplate.update("update inventory_stock set reserved = reserved - 1 where sku_id = ?",
                fixture.firstSku());
        inventoryReconciliation.reconcile();
        assertThat(meterRegistry.get("shop.inventory.reconciliation.mismatched.skus").gauge().value()).isZero();
        assertThat(meterRegistry.get("shop.inventory.reconciliation.difference.units").gauge().value()).isZero();
        assertThat(meterRegistry.get("shop.inventory.reconciliation.failures").counter().count()).isZero();

        jdbcTemplate.update("update shop_order set expires_at = ? where id = ?",
                LocalDateTime.now(ZoneOffset.UTC).minusDays(1), order.id());
        expiryScanner.scan();
        assertThat(meterRegistry.get("shop.order.expiry.overdue.pending").gauge().value()).isZero();
        assertThat(meterRegistry.get("shop.order.expiry.last.success.timestamp").gauge().value()).isPositive();
        assertThat(meterRegistry.get("shop.order.expiry.failures").counter().count()).isZero();
        assertStock(fixture.firstSku(), 5, 0);
        assertThat(orderRepository.findById(order.id()).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    void customerAndAdminOrderEndpointsEnforceIdentityAndExposeSnapshots() throws Exception {
        Fixture fixture = fixture(5, 0);
        String buyerName = "http-buyer-" + UUID.randomUUID().toString().substring(0, 8);
        Long buyerId = authService.register(buyerName, "http-buyer-password").id();
        String otherName = "http-other-" + UUID.randomUUID().toString().substring(0, 8);
        authService.register(otherName, "http-other-password");
        Long addressId = address(buyerId, "HTTP 验收买家");
        HttpSession buyer = customerLogin(buyerName, "http-buyer-password");
        HttpSession other = customerLogin(otherName, "http-other-password");

        MvcResult previewResult = mockMvc.perform(post("/api/customer/checkout/preview")
                        .session(buyer.session()).cookie(buyer.csrf())
                        .header("X-XSRF-TOKEN", buyer.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":%d,"items":[{"skuId":%d,"quantity":2}]}
                                """.formatted(addressId, fixture.firstSku())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmountCents").value(25_600))
                .andReturn();
        JsonNode preview = objectMapper.readTree(previewResult.getResponse().getContentAsString());
        long total = preview.get("totalAmountCents").asLong();
        String fingerprint = preview.get("quoteFingerprint").asText();

        MvcResult createResult = mockMvc.perform(post("/api/customer/orders")
                        .session(buyer.session()).cookie(buyer.csrf())
                        .header("X-XSRF-TOKEN", buyer.csrf().getValue())
                        .header("Idempotency-Key", "http-create-key")
                        .header("X-Shop-Traffic-Source", "simulator")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":%d,"items":[{"skuId":%d,"quantity":2}],
                                 "expectedTotalCents":%d,"quoteFingerprint":"%s"}
                                """.formatted(addressId, fixture.firstSku(), total, fingerprint)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.items[0].productName").isNotEmpty())
                .andReturn();
        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        long orderId = created.get("id").asLong();

        mockMvc.perform(get("/api/customer/orders/" + orderId)
                        .session(other.session()).cookie(other.csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ORDER_NOT_FOUND"));
        mockMvc.perform(get("/api/customer/orders").session(buyer.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].orderNo").value(created.get("orderNo").asText()));
        mockMvc.perform(post("/api/customer/orders/" + orderId + "/payments")
                        .session(buyer.session()).cookie(buyer.csrf())
                        .header("X-XSRF-TOKEN", buyer.csrf().getValue())
                        .header("Idempotency-Key", "http-pay-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"SUCCESS\",\"providerReference\":\"http-mock-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("SUCCESS"))
                .andExpect(jsonPath("$.order.status").value("PAID"));

        HttpSession admin = adminLogin();
        mockMvc.perform(get("/api/admin/orders").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].customerUsername").value(buyerName));
        mockMvc.perform(get("/api/admin/orders/" + orderId).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipientName").value("HTTP 验收买家"))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
        mockMvc.perform(get("/api/admin/orders").session(buyer.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    private Attempt runCreate(Long buyer, Long address, String key, CheckoutPreviewResponse quote,
                              List<CheckoutItemRequest> items) {
        try {
            OrderResponse response = create(buyer, address, key, items, quote);
            return new Attempt(true, response.id(), null);
        } catch (ApiException ex) {
            return new Attempt(false, null, ex.code());
        }
    }

    private HttpSession customerLogin(String username, String password) throws Exception {
        return login("/api/customer/auth/csrf", "/api/customer/auth/login", username, password);
    }

    private HttpSession adminLogin() throws Exception {
        return login("/api/admin/auth/csrf", "/api/admin/auth/login", "admin", "test-admin-password");
    }

    private HttpSession login(String csrfEndpoint, String loginEndpoint,
                              String username, String password) throws Exception {
        MvcResult csrfResult = mockMvc.perform(get(csrfEndpoint)).andExpect(status().isOk()).andReturn();
        Cookie csrf = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrf).isNotNull();
        MvcResult result = mockMvc.perform(post(loginEndpoint)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}"
                                .formatted(username, password)))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return new HttpSession(csrf, session);
    }

    private Fixture fixture(int firstStock, int secondStock) {
        Category category = categoryRepository.findAllByOrderBySortOrderAscIdAsc().getFirst();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        Product product = new Product(category, "订单闭环测试 " + suffix, "order-flow-" + suffix,
                "订单与库存预留集成测试", null);
        ProductSku first = new ProductSku(product, "ORDER-" + suffix + "-A", "标准版", 12_800L, true, 1);
        ProductSku second = new ProductSku(product, "ORDER-" + suffix + "-B", "尊享版", 25_900L, true, 2);
        product.addSku(first);
        product.addSku(second);
        product.publish(LocalDateTime.now(ZoneOffset.UTC));
        Product saved = productRepository.saveAndFlush(product);
        inventoryService.ensureStockRows(saved.getSkus());
        if (firstStock > 0) {
            inventoryService.adjust(saved.getSkus().get(0).getId(),
                    new InventoryAdjustmentRequest("seed-" + UUID.randomUUID(), firstStock, "订单测试初始化"),
                    "integration-test");
        }
        if (secondStock > 0) {
            inventoryService.adjust(saved.getSkus().get(1).getId(),
                    new InventoryAdjustmentRequest("seed-" + UUID.randomUUID(), secondStock, "订单测试初始化"),
                    "integration-test");
        }
        return new Fixture(saved.getSkus().get(0).getId(), saved.getSkus().get(1).getId());
    }

    private Long buyer(String prefix) {
        return authService.register(prefix + "-" + UUID.randomUUID().toString().substring(0, 8),
                "integration-password").id();
    }

    private Long address(Long customerId, String recipient) {
        return addressService.create(customerId, new AddressRequest(
                recipient, "13800001234", "上海市", "上海市", "浦东新区",
                "世纪大道 100 号", null)).id();
    }

    private CheckoutPreviewResponse preview(Long buyer, Long address, List<CheckoutItemRequest> items) {
        return orderService.preview(buyer, new CheckoutPreviewRequest(address, items));
    }

    private OrderResponse create(Long buyer, Long address, String key,
                                 List<CheckoutItemRequest> items, CheckoutPreviewResponse quote) {
        return orderService.create(buyer, key, "browser", new CreateOrderRequest(
                address, items, quote.totalAmountCents(), quote.quoteFingerprint()));
    }

    private void assertStock(Long skuId, int available, int reserved) {
        InventoryStock stock = stockRepository.findById(skuId).orElseThrow();
        assertThat(stock.getAvailable()).isEqualTo(available);
        assertThat(stock.getReserved()).isEqualTo(reserved);
    }

    private double counterCount(String name, String tag, String value) {
        Counter counter = meterRegistry.find(name).tag(tag, value).counter();
        return counter == null ? 0 : counter.count();
    }

    private record Fixture(Long firstSku, Long secondSku) {
    }

    private record Attempt(boolean success, Long orderId, String error) {
    }

    private record RaceResult(String action, String status, String error) {
    }

    private record HttpSession(Cookie csrf, MockHttpSession session) {
    }
}
