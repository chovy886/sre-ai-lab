package com.sreai.shop.inventory.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class InventoryDtos {

    private InventoryDtos() {
    }

    public record InventoryRowResponse(
            Long skuId,
            Long productId,
            String productName,
            String skuCode,
            String specLabel,
            long priceCents,
            boolean skuEnabled,
            String productStatus,
            int available,
            int reserved,
            Instant updatedAt) {
    }

    public record InventoryAdjustmentRequest(
            @NotBlank(message = "调整请求号不能为空")
            @Size(max = 80, message = "调整请求号不超过 80 个字符")
            @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._:-]*", message = "调整请求号格式不正确")
            String requestNo,
            @NotNull(message = "库存增量不能为空")
            @Min(value = -1_000_000, message = "单次减少库存不能超过 1000000")
            @Max(value = 1_000_000, message = "单次增加库存不能超过 1000000")
            Integer quantityDelta,
            @NotBlank(message = "调整原因不能为空") @Size(max = 240, message = "调整原因不超过 240 个字符")
            String reason) {
    }

    public record InventoryAdjustmentResponse(
            Long skuId,
            int availableBefore,
            int availableDelta,
            int availableAfter,
            int reservedAfter,
            String requestNo,
            String operatorId,
            String reason,
            Instant createdAt) {
    }
}
