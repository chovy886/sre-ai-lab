package com.sreai.shop;

import com.sreai.shop.audit.repository.AuditEventRepository;
import com.sreai.shop.catalog.domain.Category;
import com.sreai.shop.catalog.domain.Product;
import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.repository.CategoryRepository;
import com.sreai.shop.catalog.repository.ProductRepository;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.service.CustomerAddressService;
import com.sreai.shop.customer.service.CustomerAuthService;
import com.sreai.shop.customer.web.CustomerDtos.AddressRequest;
import com.sreai.shop.fulfillment.repository.ShipmentRepository;
import com.sreai.shop.inventory.domain.InventoryStock;
import com.sreai.shop.inventory.repository.InventoryMovementRepository;
import com.sreai.shop.inventory.repository.InventoryStockRepository;
import com.sreai.shop.inventory.service.InventoryService;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryAdjustmentRequest;
import com.sreai.shop.order.repository.ShopOrderRepository;
import com.sreai.shop.order.service.AfterSalesService;
import com.sreai.shop.order.service.OrderApplicationService;
import com.sreai.shop.order.service.ShopBusinessMetrics;
import com.sreai.shop.order.web.AfterSalesDtos.ApproveRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.CreateRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.ReceiveReturnRequest;
import com.sreai.shop.order.web.AfterSalesDtos.RefundActionResponse;
import com.sreai.shop.order.web.AfterSalesDtos.RejectRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.ShipOrderRequest;
import com.sreai.shop.order.web.AfterSalesDtos.SubmitReturnRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutItemRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewResponse;
import com.sreai.shop.order.web.OrderDtos.CreateOrderRequest;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import com.sreai.shop.order.web.OrderDtos.PaymentRequest;
import com.sreai.shop.payment.domain.PaymentOutcome;
import com.sreai.shop.payment.domain.PaymentResult;
import com.sreai.shop.payment.repository.PaymentAttemptRepository;
import com.sreai.shop.refund.domain.RefundStatus;
import com.sreai.shop.refund.repository.RefundRequestRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-fulfillment-refund;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1",
        "shop.order.expiry-seconds=3600",
        "shop.order.expiry-scan-initial-ms=3600000",
        "shop.metrics.refresh-ms=3600000"
})
@ActiveProfiles("test")
@AutoConfigureObservability
@AutoConfigureMockMvc
@Sql(statements = {
        "DELETE FROM refund_request",
        "DELETE FROM shipment",
        "DELETE FROM audit_event",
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
class FulfillmentRefundIntegrationTest {

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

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
    private OrderApplicationService orderService;

    @Autowired
    private AfterSalesService afterSalesService;

    @Autowired
    private ShopOrderRepository orderRepository;

    @Autowired
    private ShipmentRepository shipmentRepository;

    @Autowired
    private RefundRequestRepository refundRequestRepository;

    @Autowired
    private PaymentAttemptRepository paymentAttemptRepository;

    @Autowired
    private AuditEventRepository auditEventRepository;

    @Autowired
    private ShopBusinessMetrics metrics;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shippedOrderReturnRefundAndRepeatedActionsConserveInventory() {
        Long skuId = stockedSku("履约退款路径", 3);
        CustomerFixture customer = buyerWithAddress("fulfillment-buyer");
        OrderResponse paid = paidOrder(customer, skuId, 2, "fulfillment-pay");
        assertStock(skuId, 1, 0);

        OrderResponse shipped = afterSalesService.ship(
                "env-admin", "admin", paid.id(), "fulfillment-ship-1",
                new ShipOrderRequest("顺丰模拟", "SF-100001", "演示包裹"));
        assertThat(shipped.status()).isEqualTo("SHIPPED");
        assertThat(shipped.shipment().carrier()).isEqualTo("顺丰模拟");
        assertThat(shipped.shipment().trackingNo()).isEqualTo("SF-100001");
        assertThat(shipped.shipment().receivedAt()).isNull();

        OrderResponse shippedReplay = afterSalesService.ship(
                "env-admin", "admin", paid.id(), "fulfillment-ship-1",
                new ShipOrderRequest("顺丰模拟", "SF-100001", "演示包裹"));
        assertThat(shippedReplay.shipment().id()).isEqualTo(shipped.shipment().id());
        OrderResponse shippedAgain = afterSalesService.ship(
                "env-admin", "admin", paid.id(), "fulfillment-ship-2",
                new ShipOrderRequest("其他物流", "OTHER-2", null));
        assertThat(shippedAgain.shipment().trackingNo()).isEqualTo("SF-100001");
        assertThat(shipmentRepository.count()).isEqualTo(1);

        OrderResponse completed = afterSalesService.confirmReceipt(
                customer.id(), paid.id(), "fulfillment-receive-1");
        assertThat(completed.status()).isEqualTo("COMPLETED");
        assertThat(completed.shipment().receivedAt()).isNotNull();
        OrderResponse completedReplay = afterSalesService.confirmReceipt(
                customer.id(), paid.id(), "fulfillment-receive-1");
        assertThat(completedReplay.shipment().receivedAt().truncatedTo(ChronoUnit.MILLIS))
                .isEqualTo(completed.shipment().receivedAt().truncatedTo(ChronoUnit.MILLIS));
        afterSalesService.confirmReceipt(customer.id(), paid.id(), "fulfillment-receive-2");
        assertStock(skuId, 1, 0);

        RefundActionResponse requested = afterSalesService.requestRefund(
                customer.id(), paid.id(), "fulfillment-refund-request-1",
                new CreateRefundRequest("商品不满足预期"));
        assertThat(requested.order().status()).isEqualTo("COMPLETED");
        assertThat(requested.refund().status()).isEqualTo("REQUESTED");
        assertThat(requested.refund().amountCents()).isEqualTo(paid.totalAmountCents());

        RefundActionResponse approved = afterSalesService.approveRefund(
                "env-admin", "admin", requested.refund().id(), "fulfillment-approve-1",
                new ApproveRefundRequest("同意退货"));
        assertThat(approved.refund().status()).isEqualTo("WAITING_RETURN");
        assertThat(approved.order().status()).isEqualTo("COMPLETED");
        assertStock(skuId, 1, 0);
        assertThatThrownBy(() -> afterSalesService.rejectRefund(
                "env-admin", "admin", requested.refund().id(), "fulfillment-reject-after-approval",
                new RejectRefundRequest("审核通过后不能再驳回")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("REFUND_NOT_REJECTABLE"));
        afterSalesService.approveRefund(
                "env-admin", "admin", requested.refund().id(), "fulfillment-approve-2",
                new ApproveRefundRequest("重复审批"));
        assertThat(refundRequestRepository.count()).isEqualTo(1);

        RefundActionResponse returnSubmitted = afterSalesService.submitReturn(
                customer.id(), requested.refund().id(), "fulfillment-return-1",
                new SubmitReturnRequest("反向模拟物流", "RT-200002", "原包装退回"));
        assertThat(returnSubmitted.refund().returnTrackingNo()).isEqualTo("RT-200002");
        assertThat(returnSubmitted.refund().returnSubmittedAt()).isNotNull();
        afterSalesService.submitReturn(
                customer.id(), requested.refund().id(), "fulfillment-return-1",
                new SubmitReturnRequest("反向模拟物流", "RT-200002", "原包装退回"));
        assertThat(refundRequestRepository.count()).isEqualTo(1);

        long movementsBeforeReturn = movementRepository.count();
        RefundActionResponse refunded = afterSalesService.receiveReturn(
                "env-admin", "admin", requested.refund().id(), "fulfillment-return-receive-1",
                new ReceiveReturnRequest("验收完整"));
        assertThat(refunded.refund().status()).isEqualTo("SUCCEEDED");
        assertThat(refunded.order().status()).isEqualTo("REFUNDED");
        assertStock(skuId, 3, 0);
        assertThat(movementRepository.count()).isEqualTo(movementsBeforeReturn + 1);

        afterSalesService.receiveReturn(
                "env-admin", "admin", requested.refund().id(), "fulfillment-return-receive-1",
                new ReceiveReturnRequest("验收完整"));
        assertThatThrownBy(() -> afterSalesService.receiveReturn(
                "env-admin", "admin", requested.refund().id(), "fulfillment-return-receive-1",
                new ReceiveReturnRequest("同键不同备注")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("IDEMPOTENCY_CONFLICT"));
        afterSalesService.receiveReturn(
                "env-admin", "admin", requested.refund().id(), "fulfillment-return-receive-2",
                new ReceiveReturnRequest("新幂等键重复入库"));
        assertStock(skuId, 3, 0);
        assertThat(movementRepository.count()).isEqualTo(movementsBeforeReturn + 1);
        assertThat(movementRepository.findAll().stream()
                .filter(movement -> "REFUND_RESTOCK".equals(movement.getMovementType()))
                .count()).isEqualTo(1);
        assertThat(paymentAttemptRepository.findAll()).singleElement()
                .satisfies(attempt -> assertThat(attempt.getResult()).isEqualTo(PaymentResult.SUCCESS));

        assertThat(auditEventRepository.findAll().stream().map(event -> event.getAction()))
                .contains(
                        "ORDER_CREATED",
                        "PAYMENT_SUCCEEDED",
                        "SHIPMENT_CREATED",
                        "ORDER_RECEIVED",
                        "REFUND_REQUESTED",
                        "REFUND_APPROVED",
                        "REFUND_RETURN_SUBMITTED",
                        "REFUND_RETURN_RECEIVED",
                        "REFUND_COMPLETED");
        metrics.refreshGauges();
        assertThat(meterRegistry.get("shop.refund.completed").tag("stage", "returned").counter().count())
                .isGreaterThanOrEqualTo(1);
        assertThat(meterRegistry.get("shop.orders.current").tag("status", "refunded").gauge().value())
                .isEqualTo(1);
    }

    @Test
    void beforeShipmentRefundRejectionResubmissionAndIsolationAreIdempotent() {
        Long skuId = stockedSku("未发货退款路径", 4);
        CustomerFixture customer = buyerWithAddress("before-ship-buyer");
        CustomerFixture other = buyerWithAddress("before-ship-other");
        OrderResponse paid = paidOrder(customer, skuId, 2, "before-ship-pay");
        assertStock(skuId, 2, 0);

        assertThatThrownBy(() -> afterSalesService.requestRefund(
                other.id(), paid.id(), "foreign-refund",
                new CreateRefundRequest("越权退款")))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("ORDER_NOT_FOUND"));

        RefundActionResponse requested = afterSalesService.requestRefund(
                customer.id(), paid.id(), "before-ship-refund-1",
                new CreateRefundRequest("尚未发货"));
        assertThatThrownBy(() -> afterSalesService.ship(
                "env-admin", "admin", paid.id(), "blocked-ship",
                new ShipOrderRequest("顺丰模拟", "BLOCKED-1", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("REFUND_IN_PROGRESS"));
        assertThat(shipmentRepository.count()).isZero();

        assertThatThrownBy(() -> afterSalesService.submitReturn(
                other.id(), requested.refund().id(), "foreign-return",
                new SubmitReturnRequest("越权物流", "FOREIGN-1", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo("REFUND_NOT_FOUND"));

        RefundActionResponse rejected = afterSalesService.rejectRefund(
                "env-admin", "admin", requested.refund().id(), "before-ship-reject-1",
                new RejectRefundRequest("请补充原因"));
        assertThat(rejected.refund().status()).isEqualTo("REJECTED");
        assertThat(rejected.order().status()).isEqualTo("PAID");
        assertStock(skuId, 2, 0);

        RefundActionResponse resubmitted = afterSalesService.requestRefund(
                customer.id(), paid.id(), "before-ship-refund-2",
                new CreateRefundRequest("补充原因后重新申请"));
        assertThat(resubmitted.refund().id()).isEqualTo(requested.refund().id());
        assertThat(resubmitted.refund().status()).isEqualTo("REQUESTED");
        assertThat(resubmitted.refund().reason()).isEqualTo("补充原因后重新申请");

        long movementsBeforeRefund = movementRepository.count();
        RefundActionResponse refunded = afterSalesService.approveRefund(
                "env-admin", "admin", requested.refund().id(), "before-ship-approve-1",
                new ApproveRefundRequest("未发货直接退款"));
        assertThat(refunded.refund().status()).isEqualTo("SUCCEEDED");
        assertThat(refunded.order().status()).isEqualTo("REFUNDED");
        assertStock(skuId, 4, 0);
        assertThat(movementRepository.count()).isEqualTo(movementsBeforeRefund + 1);

        RefundActionResponse replayApproval = afterSalesService.approveRefund(
                "env-admin", "admin", requested.refund().id(), "before-ship-approve-1",
                new ApproveRefundRequest("未发货直接退款"));
        assertThat(replayApproval.refund().status()).isEqualTo("SUCCEEDED");
        RefundActionResponse replayRequest = afterSalesService.requestRefund(
                customer.id(), paid.id(), "before-ship-refund-3",
                new CreateRefundRequest("已退款后再次申请"));
        assertThat(replayRequest.refund().status()).isEqualTo("SUCCEEDED");
        assertStock(skuId, 4, 0);
        assertThat(movementRepository.findAll().stream()
                .filter(movement -> "REFUND_RESTOCK".equals(movement.getMovementType()))
                .count()).isEqualTo(1);
        assertThat(refundRequestRepository.findById(requested.refund().id()).orElseThrow().getStatus())
                .isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(orderRepository.findById(paid.id()).orElseThrow().getStatus().name())
                .isEqualTo("REFUNDED");
        assertThat(paymentAttemptRepository.findAll()).singleElement()
                .satisfies(attempt -> assertThat(attempt.getAmountCents()).isPositive());
        metrics.refreshGauges();
        assertThat(meterRegistry.get("shop.refund.completed").tag("stage", "before_shipment")
                .counter().count()).isGreaterThanOrEqualTo(1);
    }

    @Test
    void httpAfterSalesEndpointsEnforceRolesIsolationAndIdempotencyKeys() throws Exception {
        Long skuId = stockedSku("HTTP 履约退款", 2);
        CustomerFixture buyer = buyerWithAddress("http-fulfillment-buyer");
        CustomerFixture other = buyerWithAddress("http-fulfillment-other");
        OrderResponse paid = paidOrder(buyer, skuId, 1, "http-fulfillment-pay");

        HttpAuth buyerAuth = customerLogin(buyer.username());
        HttpAuth otherAuth = customerLogin(other.username());
        HttpAuth adminAuth = adminLogin();

        mockMvc.perform(post("/api/admin/orders/{id}/ship", paid.id())
                        .session(buyerAuth.session()).cookie(buyerAuth.csrf())
                        .header("X-XSRF-TOKEN", buyerAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-ship-forbidden")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"顺丰模拟\",\"trackingNo\":\"HTTP-SF-1\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/admin/orders/{id}/ship", paid.id())
                        .session(adminAuth.session()).cookie(adminAuth.csrf())
                        .header("X-XSRF-TOKEN", adminAuth.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"顺丰模拟\",\"trackingNo\":\"HTTP-SF-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_KEY_REQUIRED"));

        mockMvc.perform(post("/api/admin/orders/{id}/ship", paid.id())
                        .session(adminAuth.session()).cookie(adminAuth.csrf())
                        .header("X-XSRF-TOKEN", adminAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-ship-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"顺丰模拟\",\"trackingNo\":\"HTTP-SF-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"))
                .andExpect(jsonPath("$.shipment.trackingNo").value("HTTP-SF-1"));

        mockMvc.perform(post("/api/customer/orders/{id}/confirm-receipt", paid.id())
                        .session(otherAuth.session()).cookie(otherAuth.csrf())
                        .header("X-XSRF-TOKEN", otherAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-receive-other"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ORDER_NOT_FOUND"));

        mockMvc.perform(post("/api/customer/orders/{id}/confirm-receipt", paid.id())
                        .session(buyerAuth.session()).cookie(buyerAuth.csrf())
                        .header("X-XSRF-TOKEN", buyerAuth.csrf().getValue()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IDEMPOTENCY_KEY_REQUIRED"));

        mockMvc.perform(post("/api/customer/orders/{id}/confirm-receipt", paid.id())
                        .session(buyerAuth.session()).cookie(buyerAuth.csrf())
                        .header("X-XSRF-TOKEN", buyerAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-receive-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(post("/api/customer/orders/{id}/refunds", paid.id())
                        .session(otherAuth.session()).cookie(otherAuth.csrf())
                        .header("X-XSRF-TOKEN", otherAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-refund-other")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"越权退款\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ORDER_NOT_FOUND"));

        MvcResult refundResult = mockMvc.perform(post("/api/customer/orders/{id}/refunds", paid.id())
                        .session(buyerAuth.session()).cookie(buyerAuth.csrf())
                        .header("X-XSRF-TOKEN", buyerAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-refund-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"HTTP 验收退货\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refund.status").value("REQUESTED"))
                .andReturn();
        JsonNode refundBody = objectMapper.readTree(refundResult.getResponse().getContentAsString());
        long refundId = refundBody.get("refund").get("id").asLong();

        mockMvc.perform(get("/api/admin/refunds").session(buyerAuth.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mockMvc.perform(get("/api/admin/refunds").session(adminAuth.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(post("/api/admin/refunds/{id}/approve", refundId)
                        .session(adminAuth.session()).cookie(adminAuth.csrf())
                        .header("X-XSRF-TOKEN", adminAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-approve-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"同意退货\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refund.status").value("WAITING_RETURN"));

        mockMvc.perform(post("/api/customer/refunds/{id}/return", refundId)
                        .session(buyerAuth.session()).cookie(buyerAuth.csrf())
                        .header("X-XSRF-TOKEN", buyerAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-return-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"carrier\":\"反向模拟物流\",\"trackingNo\":\"HTTP-RT-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refund.returnTrackingNo").value("HTTP-RT-1"));

        mockMvc.perform(post("/api/admin/refunds/{id}/receive-return", refundId)
                        .session(adminAuth.session()).cookie(adminAuth.csrf())
                        .header("X-XSRF-TOKEN", adminAuth.csrf().getValue())
                        .header("Idempotency-Key", "http-receive-return-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"验收完整\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refund.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.order.status").value("REFUNDED"));

        mockMvc.perform(get("/api/admin/audit-events")
                        .param("action", "REFUND_COMPLETED")
                        .param("targetType", "REFUND")
                        .param("targetId", Long.toString(refundId))
                        .session(adminAuth.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].action").value("REFUND_COMPLETED"));
        mockMvc.perform(get("/api/admin/audit-events").session(buyerAuth.session()))
                .andExpect(status().isForbidden());
        assertStock(skuId, 2, 0);
    }

    private HttpAuth customerLogin(String username) throws Exception {
        return login("/api/customer/auth/csrf", "/api/customer/auth/login",
                username, "integration-password");
    }

    private HttpAuth adminLogin() throws Exception {
        return login("/api/admin/auth/csrf", "/api/admin/auth/login",
                "admin", "test-admin-password");
    }

    private HttpAuth login(String csrfEndpoint, String loginEndpoint,
                           String username, String password) throws Exception {
        MvcResult csrfResult = mockMvc.perform(get(csrfEndpoint))
                .andExpect(status().isOk())
                .andReturn();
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
        return new HttpAuth(csrf, session);
    }

    private CustomerFixture buyerWithAddress(String prefix) {
        String username = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        Long customerId = authService.register(username, "integration-password").id();
        Long addressId = addressService.create(customerId, new AddressRequest(
                "退款验收买家", "13800004567", "上海市", "上海市", "浦东新区",
                "测试路 88 号", null)).id();
        return new CustomerFixture(customerId, addressId, username);
    }

    private OrderResponse paidOrder(CustomerFixture customer, Long skuId, int quantity, String keyPrefix) {
        List<CheckoutItemRequest> items = List.of(new CheckoutItemRequest(skuId, quantity));
        CheckoutPreviewResponse quote = orderService.preview(
                customer.id(), new CheckoutPreviewRequest(customer.addressId(), items));
        OrderResponse order = orderService.create(
                customer.id(), keyPrefix + "-create", "browser",
                new CreateOrderRequest(
                        customer.addressId(), items, quote.totalAmountCents(), quote.quoteFingerprint()));
        assertThat(orderService.pay(
                customer.id(), order.id(), keyPrefix + "-success",
                new PaymentRequest(PaymentOutcome.SUCCESS, "MOCK-" + keyPrefix)).result())
                .isEqualTo(PaymentResult.SUCCESS);
        return orderService.get(customer.id(), order.id());
    }

    private Long stockedSku(String namePrefix, int stock) {
        Category category = categoryRepository.findAllByOrderBySortOrderAscIdAsc().getFirst();
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        Product product = new Product(
                category,
                namePrefix + " " + suffix,
                "fulfillment-refund-" + suffix,
                "履约与退款集成测试",
                null);
        ProductSku sku = new ProductSku(
                product, "FR-" + suffix, "标准版", 18_800L, true, 1);
        product.addSku(sku);
        product.publish(LocalDateTime.now(ZoneOffset.UTC));
        Product saved = productRepository.saveAndFlush(product);
        inventoryService.ensureStockRows(saved.getSkus());
        Long skuId = saved.getSkus().getFirst().getId();
        inventoryService.adjust(
                skuId,
                new InventoryAdjustmentRequest("fr-seed-" + UUID.randomUUID(), stock, "履约退款测试初始化"),
                "integration-test");
        return skuId;
    }

    private void assertStock(Long skuId, int available, int reserved) {
        InventoryStock stock = stockRepository.findById(skuId).orElseThrow();
        assertThat(stock.getAvailable()).isEqualTo(available);
        assertThat(stock.getReserved()).isEqualTo(reserved);
    }

    private record CustomerFixture(Long id, Long addressId, String username) {
    }

    private record HttpAuth(Cookie csrf, MockHttpSession session) {
    }
}
