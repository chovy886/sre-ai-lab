package com.sreai.shop.order.web;

import com.sreai.shop.order.service.OrderApplicationService;
import com.sreai.shop.order.web.OrderDtos.OrderPageResponse;
import com.sreai.shop.order.web.OrderDtos.OrderResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/orders")
public class AdminOrderController {

    private final OrderApplicationService orderService;

    public AdminOrderController(OrderApplicationService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public OrderPageResponse list(@RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return orderService.adminList(page, size);
    }

    @GetMapping("/{orderId}")
    public OrderResponse get(@PathVariable Long orderId) {
        return orderService.adminGet(orderId);
    }
}
