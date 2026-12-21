package com.sreai.shop.order.web;

import com.sreai.shop.auth.ShopPrincipal;
import com.sreai.shop.order.service.AfterSalesService;
import com.sreai.shop.order.web.AfterSalesDtos.CreateRefundRequest;
import com.sreai.shop.order.web.AfterSalesDtos.RefundActionResponse;
import com.sreai.shop.order.web.AfterSalesDtos.SubmitReturnRequest;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer")
public class CustomerAfterSalesController {

    private final AfterSalesService afterSalesService;

    public CustomerAfterSalesController(AfterSalesService afterSalesService) {
        this.afterSalesService = afterSalesService;
    }

    @PostMapping("/orders/{orderId}/confirm-receipt")
    public OrderResponse confirmReceipt(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable Long orderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return afterSalesService.confirmReceipt(customerId(principal), orderId, idempotencyKey);
    }

    @PostMapping("/orders/{orderId}/refunds")
    public RefundActionResponse requestRefund(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable Long orderId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateRefundRequest request) {
        return afterSalesService.requestRefund(customerId(principal), orderId, idempotencyKey, request);
    }

    @PostMapping("/refunds/{refundId}/return")
    public RefundActionResponse submitReturn(
            @AuthenticationPrincipal ShopPrincipal principal,
            @PathVariable Long refundId,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SubmitReturnRequest request) {
        return afterSalesService.submitReturn(customerId(principal), refundId, idempotencyKey, request);
    }

    private static Long customerId(ShopPrincipal principal) {
        return Long.valueOf(principal.id());
    }
}
