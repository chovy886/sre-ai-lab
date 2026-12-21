package com.sreai.shop.order.web;

import com.sreai.shop.auth.ShopPrincipal;
import com.sreai.shop.order.service.AfterSalesService;
import com.sreai.shop.order.web.AfterSalesDtos.ApproveRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.ReceiveReturnRequest;
import com.sreai.shop.order.web.AfterSalesDtos.RefundActionResponse;
import com.sreai.shop.order.web.AfterSalesDtos.RefundPageResponse;
import com.sreai.shop.order.web.AfterSalesDtos.RejectRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.ShipOrderRequest;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminAfterSalesController {

    private final AfterSalesService afterSalesService;

    public AdminAfterSalesController(AfterSalesService afterSalesService) {
        this.afterSalesService = afterSalesService;
    }

    @PostMapping("/orders/{orderId}/ship")
    public OrderResponse ship(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable Long orderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ShipOrderRequest request) {
        return afterSalesService.ship(
                principal.id(), principal.username(), orderId, idempotencyKey, request);
    }

    @GetMapping("/refunds")
    public RefundPageResponse listRefunds(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return afterSalesService.adminList(page, size);
    }

    @PostMapping("/refunds/{refundId}/approve")
    public RefundActionResponse approveRefund(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable Long refundId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ApproveRefundRequest request) {
        return afterSalesService.approveRefund(
                principal.id(), principal.username(), refundId, idempotencyKey, request);
    }

    @PostMapping("/refunds/{refundId}/reject")
    public RefundActionResponse rejectRefund(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable Long refundId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody RejectRefundRequest request) {
        return afterSalesService.rejectRefund(
                principal.id(), principal.username(), refundId, idempotencyKey, request);
    }

    @PostMapping("/refunds/{refundId}/receive-return")
    public RefundActionResponse receiveReturn(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable Long refundId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ReceiveReturnRequest request) {
        return afterSalesService.receiveReturn(
                principal.id(), principal.username(), refundId, idempotencyKey, request);
    }
}
