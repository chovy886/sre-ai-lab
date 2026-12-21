package com.sreai.shop.cart.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public final class CartDtos {

    private CartDtos() {
    }

    public record CartMutationRequest(
            @NotNull(message = "必须选择商品规格") Long skuId,
            @NotNull(message = "数量不能为空")
            @Min(value = 1, message = "数量至少为 1")
            @Max(value = 99, message = "单个规格数量不能超过 99")
            Integer quantity) {
    }

    public record CartQuantityRequest(
            @NotNull(message = "数量不能为空")
            @Min(value = 1, message = "数量至少为 1")
            @Max(value = 99, message = "单个规格数量不能超过 99")
            Integer quantity) {
    }

    public record CartItemResponse(
            Long itemId,
            Long skuId,
            Long productId,
            String productName,
            String productSlug,
            String imageUrl,
            String skuCode,
            String specLabel,
            long unitPriceCents,
            int quantity,
            long lineTotalCents,
            int availableStock,
            int reservedStock,
            boolean purchasable,
            boolean stockEnough) {
    }

    public record CartResponse(
            List<CartItemResponse> items,
            int totalQuantity,
            long totalPriceCents) {
    }
}
