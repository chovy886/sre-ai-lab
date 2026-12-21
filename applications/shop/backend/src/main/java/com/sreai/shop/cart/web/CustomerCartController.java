package com.sreai.shop.cart.web;

import com.sreai.shop.auth.ShopPrincipal;
import com.sreai.shop.cart.service.CartService;
import com.sreai.shop.cart.web.CartDtos.CartMutationRequest;
import com.sreai.shop.cart.web.CartDtos.CartQuantityRequest;
import com.sreai.shop.cart.web.CartDtos.CartResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customer/cart")
public class CustomerCartController {

    private final CartService cartService;

    public CustomerCartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponse get(@AuthenticationPrincipal ShopPrincipal principal) {
        return cartService.getCart(customerId(principal));
    }

    @PostMapping("/items")
    public CartResponse add(@AuthenticationPrincipal ShopPrincipal principal,
                            @Valid @RequestBody CartMutationRequest request) {
        return cartService.addItem(customerId(principal), request);
    }

    @PutMapping("/items/{skuId}")
    public CartResponse update(@AuthenticationPrincipal ShopPrincipal principal,
                               @PathVariable Long skuId,
                               @Valid @RequestBody CartQuantityRequest request) {
        return cartService.updateItem(customerId(principal), skuId, request.quantity());
    }

    @DeleteMapping("/items/{skuId}")
    public CartResponse remove(@AuthenticationPrincipal ShopPrincipal principal, @PathVariable Long skuId) {
        return cartService.removeItem(customerId(principal), skuId);
    }

    private Long customerId(ShopPrincipal principal) {
        return Long.valueOf(principal.id());
    }
}
