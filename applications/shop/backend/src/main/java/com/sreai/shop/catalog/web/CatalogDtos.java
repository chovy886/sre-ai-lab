package com.sreai.shop.catalog.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class CatalogDtos {

    private CatalogDtos() {
    }

    public record CategoryRequest(
            @NotBlank(message = "分类名称不能为空") @Size(max = 80, message = "分类名称不超过 80 个字符") String name,
            @NotBlank(message = "分类标识不能为空")
            @Size(max = 80, message = "分类标识不超过 80 个字符")
            @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*", message = "分类标识仅支持小写字母、数字和连字符")
            String slug) {
    }

    public record CategoryResponse(Long id, String name, String slug, int sortOrder) {
    }

    public record SkuRequest(
            Long id,
            @NotBlank(message = "SKU 编码不能为空")
            @Size(max = 64, message = "SKU 编码不超过 64 个字符")
            @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_-]*", message = "SKU 编码仅支持字母、数字、下划线和连字符")
            String skuCode,
            @NotBlank(message = "规格名称不能为空") @Size(max = 120, message = "规格名称不超过 120 个字符") String specLabel,
            @NotNull(message = "价格不能为空")
            @Min(value = 0, message = "价格不能为负数")
            @Max(value = 9_999_999_900L, message = "价格超出上限")
            Long priceCents,
            Boolean enabled) {
    }

    public record ProductRequest(
            @NotNull(message = "必须选择分类") Long categoryId,
            @NotBlank(message = "商品名称不能为空") @Size(max = 120, message = "商品名称不超过 120 个字符") String name,
            @NotBlank(message = "商品标识不能为空")
            @Size(max = 140, message = "商品标识不超过 140 个字符")
            @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*", message = "商品标识仅支持小写字母、数字和连字符")
            String slug,
            @Size(max = 5000, message = "商品描述不超过 5000 个字符") String description,
            @Size(max = 500, message = "商品图片地址不超过 500 个字符") String imageUrl,
            @Valid
            @NotEmpty(message = "至少需要一个商品规格")
            @Size(max = 50, message = "单个商品最多 50 个规格")
            List<SkuRequest> skus) {
    }

    public record SkuResponse(Long id, String skuCode, String specLabel, long priceCents, boolean enabled) {
    }

    public record AdminProductResponse(
            Long id,
            String name,
            String slug,
            String description,
            String imageUrl,
            String status,
            Long categoryId,
            String categoryName,
            String categorySlug,
            Instant publishedAt,
            Instant createdAt,
            Instant updatedAt,
            List<SkuResponse> skus) {
    }

    public record StoreCategoryResponse(Long id, String name, String slug) {
    }

    public record StoreSkuResponse(Long id, String specLabel, long priceCents, int availableStock) {
    }

    public record StoreProductCard(
            Long id,
            String name,
            String slug,
            String description,
            String imageUrl,
            String categoryName,
            String categorySlug,
            long minPriceCents,
            long maxPriceCents,
            int skuCount,
            Instant publishedAt) {
    }

    public record StoreProductDetail(
            Long id,
            String name,
            String slug,
            String description,
            String imageUrl,
            String categoryName,
            String categorySlug,
            Instant publishedAt,
            List<StoreSkuResponse> skus) {
    }
}
