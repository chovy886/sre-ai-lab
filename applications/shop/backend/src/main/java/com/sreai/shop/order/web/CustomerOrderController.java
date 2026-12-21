package com.sreai.shop.order.web;

import com.sreai.shop.auth.ShopPrincipal;
import com.sreai.shop.order.service.OrderApplicationService;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewResponse;
import com.sreai.shop.order.web.OrderDtos.CreateOrderRequest;
import com.sreai.shop.order.web.OrderDtos.OrderPageResponse;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import com.sreai.shop.order.web.OrderDtos.PaymentRequest;
import com.sreai.shop.order.web.OrderDtos.PaymentResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/customer")
public class CustomerOrderController {

    private final OrderApplicationService orderService;

    public CustomerOrderController(OrderApplicationService orderService) {
        this.orderService = orderService;
    }

    @PostMapping("/checkout/preview")
    public CheckoutPreviewResponse preview(@AuthenticationPrincipal ShopPrincipal principal,
                                           @Valid @RequestBody CheckoutPreviewRequest request) {
        return orderService.preview(customerId(principal), request);
    }

    @PostMapping("/orders")
    public ResponseEntity<OrderResponse> create(
            @AuthenticationPrincipal ShopPrincipal principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Shop-Traffic-Source", defaultValue = "browser") String trafficSource,
            @Valid @RequestBody CreateOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderService.create(customerId(principal), idempotencyKey, trafficSource, request));
    }

    @GetMapping("/orders")
    public OrderPageResponse list(@AuthenticationPrincipal ShopPrincipal principal,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return orderService.list(customerId(principal), page, size);
    }

    @GetMapping("/orders/{orderId}")
    public OrderResponse get(@AuthenticationPrincipal ShopPrincipal principal,
                             @PathVariable Long orderId) {
        return orderService.get(customerId(principal), orderId);
    }

    @PostMapping("/orders/{orderId}/cancel")
    public OrderResponse cancel(@AuthenticationPrincipal ShopPrincipal principal,
                                @PathVariable Long orderId) {
        return orderService.cancel(customerId(principal), orderId);
    }

    @PostMapping("/orders/{orderId}/payments")
    public PaymentResponse pay(@AuthenticationPrincipal ShopPrincipal principal,
                               @PathVariable Long orderId,
                               @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
                               @Valid @RequestBody PaymentRequest request) {
        return orderService.pay(customerId(principal), orderId, idempotencyKey, request);
    }

    private static Long customerId(ShopPrincipal principal) {
        return Long.valueOf(principal.id());
    }
}
