package com.sreai.shop.catalog;

import com.sreai.shop.catalog.domain.Category;
import com.sreai.shop.catalog.domain.Product;
import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.web.CatalogDtos.AdminProductResponse;
import com.sreai.shop.catalog.web.CatalogDtos.CategoryResponse;
import com.sreai.shop.catalog.web.CatalogDtos.SkuResponse;
import com.sreai.shop.catalog.web.CatalogDtos.StoreCategoryResponse;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductCard;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductDetail;
import com.sreai.shop.catalog.web.CatalogDtos.StoreSkuResponse;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class CatalogMapper {

    private CatalogMapper() {
    }

    public static CategoryResponse toCategoryResponse(Category category) {
        return new CategoryResponse(category.getId(), category.getName(), category.getSlug(), category.getSortOrder());
    }

    public static StoreCategoryResponse toStoreCategory(Category category) {
        return new StoreCategoryResponse(category.getId(), category.getName(), category.getSlug());
    }

    public static AdminProductResponse toAdminProduct(Product product) {
        Category category = product.getCategory();
        List<SkuResponse> skus = sortedSkus(product).stream()
                .map(sku -> new SkuResponse(
                        sku.getId(), sku.getSkuCode(), sku.getSpecLabel(), sku.getPriceCents(), sku.isEnabled()))
                .toList();
        return new AdminProductResponse(
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getDescription(),
                product.getImageUrl(),
                product.getStatus().name(),
                category.getId(),
                category.getName(),
                category.getSlug(),
                toInstant(product.getPublishedAt()),
                toInstant(product.getCreatedAt()),
                toInstant(product.getUpdatedAt()),
                skus);
    }

    public static StoreProductCard toStoreCard(Product product) {
        List<ProductSku> enabled = enabledSkus(product);
        if (enabled.isEmpty()) {
            return null;
        }
        long minPrice = enabled.stream().mapToLong(ProductSku::getPriceCents).min().orElse(0L);
        long maxPrice = enabled.stream().mapToLong(ProductSku::getPriceCents).max().orElse(0L);
        return new StoreProductCard(
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getDescription(),
                product.getImageUrl(),
                product.getCategory().getName(),
                product.getCategory().getSlug(),
                minPrice,
                maxPrice,
                enabled.size(),
                toInstant(product.getPublishedAt()));
    }

    public static StoreProductDetail toStoreDetail(Product product, Map<Long, Integer> availableStockBySkuId) {
        List<StoreSkuResponse> skus = enabledSkus(product).stream()
                .map(sku -> new StoreSkuResponse(
                        sku.getId(),
                        sku.getSpecLabel(),
                        sku.getPriceCents(),
                        availableStockBySkuId.getOrDefault(sku.getId(), 0)))
                .toList();
        return new StoreProductDetail(
                product.getId(),
                product.getName(),
                product.getSlug(),
                product.getDescription(),
                product.getImageUrl(),
                product.getCategory().getName(),
                product.getCategory().getSlug(),
                toInstant(product.getPublishedAt()),
                skus);
    }

    private static List<ProductSku> enabledSkus(Product product) {
        return sortedSkus(product).stream().filter(ProductSku::isEnabled).toList();
    }

    private static List<ProductSku> sortedSkus(Product product) {
        return product.getSkus().stream()
                .sorted(Comparator.comparingInt(ProductSku::getSortOrder)
                        .thenComparing(sku -> sku.getId() == null ? Long.MAX_VALUE : sku.getId()))
                .toList();
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
