package com.sreai.shop.catalog.service;

import com.sreai.shop.catalog.CatalogMapper;
import com.sreai.shop.catalog.domain.Product;
import com.sreai.shop.catalog.domain.ProductStatus;
import com.sreai.shop.catalog.repository.CategoryRepository;
import com.sreai.shop.catalog.repository.ProductRepository;
import com.sreai.shop.catalog.web.CatalogDtos.StoreCategoryResponse;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductCard;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductDetail;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.inventory.domain.InventoryStock;
import com.sreai.shop.inventory.repository.InventoryStockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class StoreCatalogService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final InventoryStockRepository inventoryStockRepository;

    public StoreCatalogService(CategoryRepository categoryRepository,
                               ProductRepository productRepository,
                               InventoryStockRepository inventoryStockRepository) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.inventoryStockRepository = inventoryStockRepository;
    }

    @Transactional(readOnly = true)
    public List<StoreCategoryResponse> listCategories() {
        return categoryRepository.findAllByOrderBySortOrderAscIdAsc().stream()
                .map(CatalogMapper::toStoreCategory)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StoreProductCard> listProducts(String categorySlug) {
        List<Product> products = StringUtils.hasText(categorySlug)
                ? productRepository.findWithDetailsByStatusAndCategorySlug(ProductStatus.PUBLISHED, categorySlug.trim())
                : productRepository.findWithDetailsByStatus(ProductStatus.PUBLISHED);
        return products.stream()
                .map(CatalogMapper::toStoreCard)
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional(readOnly = true)
    public StoreProductDetail getProduct(String slug) {
        Product product = productRepository.findDetailBySlugAndStatus(slug, ProductStatus.PUBLISHED)
                .filter(Product::hasEnabledSku)
                .orElseThrow(() -> ApiException.notFound("PRODUCT_NOT_FOUND", "商品不存在或已下架"));
        List<Long> skuIds = product.getSkus().stream()
                .filter(com.sreai.shop.catalog.domain.ProductSku::isEnabled)
                .map(com.sreai.shop.catalog.domain.ProductSku::getId)
                .toList();
        Map<Long, Integer> stock = inventoryStockRepository.findAllById(skuIds).stream()
                .collect(Collectors.toMap(InventoryStock::getSkuId, InventoryStock::getAvailable));
        return CatalogMapper.toStoreDetail(product, stock);
    }
}
