package com.sreai.shop.catalog.service;

import com.sreai.shop.catalog.CatalogMapper;
import com.sreai.shop.catalog.domain.Category;
import com.sreai.shop.catalog.domain.Product;
import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.domain.ProductStatus;
import com.sreai.shop.catalog.repository.CategoryRepository;
import com.sreai.shop.catalog.repository.ProductRepository;
import com.sreai.shop.catalog.repository.ProductSkuRepository;
import com.sreai.shop.catalog.web.CatalogDtos.AdminProductResponse;
import com.sreai.shop.catalog.web.CatalogDtos.CategoryRequest;
import com.sreai.shop.catalog.web.CatalogDtos.CategoryResponse;
import com.sreai.shop.catalog.web.CatalogDtos.ProductRequest;
import com.sreai.shop.catalog.web.CatalogDtos.SkuRequest;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.inventory.service.InventoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class CatalogService {

    private final CategoryRepository categoryRepository;
    private final ProductRepository productRepository;
    private final ProductSkuRepository productSkuRepository;
    private final InventoryService inventoryService;

    public CatalogService(CategoryRepository categoryRepository,
                          ProductRepository productRepository,
                          ProductSkuRepository productSkuRepository,
                          InventoryService inventoryService) {
        this.categoryRepository = categoryRepository;
        this.productRepository = productRepository;
        this.productSkuRepository = productSkuRepository;
        this.inventoryService = inventoryService;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> listCategories() {
        return categoryRepository.findAllByOrderBySortOrderAscIdAsc().stream()
                .map(CatalogMapper::toCategoryResponse)
                .toList();
    }

    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {
        String slug = request.slug().trim();
        if (categoryRepository.existsBySlug(slug)) {
            throw ApiException.conflict("CATEGORY_SLUG_EXISTS", "分类标识已存在: " + slug);
        }
        List<Category> existing = categoryRepository.findAllByOrderBySortOrderAscIdAsc();
        int nextSortOrder = existing.stream().mapToInt(Category::getSortOrder).max().orElse(0) + 10;
        Category saved = categoryRepository.save(new Category(request.name().trim(), slug, nextSortOrder));
        return CatalogMapper.toCategoryResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<AdminProductResponse> listProducts() {
        return productRepository.findAllWithDetails().stream()
                .map(CatalogMapper::toAdminProduct)
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminProductResponse getProduct(Long id) {
        return CatalogMapper.toAdminProduct(loadProduct(id));
    }

    @Transactional
    public AdminProductResponse createProduct(ProductRequest request) {
        Category category = loadCategory(request.categoryId());
        String slug = request.slug().trim();
        if (productRepository.existsBySlug(slug)) {
            throw ApiException.conflict("PRODUCT_SLUG_EXISTS", "商品标识已存在: " + slug);
        }
        List<NormalizedSku> skus = normalizeSkus(request.skus());
        List<String> codes = skus.stream().map(NormalizedSku::skuCode).toList();
        List<ProductSku> conflicts = productSkuRepository.findBySkuCodeIn(codes);
        if (!conflicts.isEmpty()) {
            throw ApiException.conflict("SKU_CODE_EXISTS", "规格编码已存在: " + conflicts.getFirst().getSkuCode());
        }

        Product product = new Product(
                category,
                request.name().trim(),
                slug,
                normalizeDescription(request.description()),
                normalizeImageUrl(request.imageUrl()));
        for (int index = 0; index < skus.size(); index++) {
            NormalizedSku sku = skus.get(index);
            boolean enabled = sku.enabled() == null || sku.enabled();
            product.addSku(new ProductSku(product, sku.skuCode(), sku.specLabel(), sku.priceCents(), enabled, index * 10));
        }
        Product saved = productRepository.saveAndFlush(product);
        inventoryService.ensureStockRows(saved.getSkus());
        return CatalogMapper.toAdminProduct(saved);
    }

    @Transactional
    public AdminProductResponse updateProduct(Long id, ProductRequest request) {
        Product product = loadProduct(id);
        Category category = loadCategory(request.categoryId());
        String slug = request.slug().trim();
        if (!product.getSlug().equals(slug) && productRepository.existsBySlug(slug)) {
            throw ApiException.conflict("PRODUCT_SLUG_EXISTS", "商品标识已存在: " + slug);
        }

        List<NormalizedSku> skus = normalizeSkus(request.skus());
        Map<Long, ProductSku> existingById = new LinkedHashMap<>();
        for (ProductSku existing : product.getSkus()) {
            existingById.put(existing.getId(), existing);
        }
        Set<Long> requestedIds = new HashSet<>();
        for (NormalizedSku sku : skus) {
            if (sku.id() == null) {
                continue;
            }
            ProductSku existing = existingById.get(sku.id());
            if (existing == null) {
                throw ApiException.badRequest("SKU_NOT_IN_PRODUCT", "规格不属于当前商品: " + sku.id());
            }
            if (!existing.getSkuCode().equals(sku.skuCode())) {
                throw ApiException.badRequest("SKU_CODE_IMMUTABLE", "已有规格的编码不可修改: " + existing.getSkuCode());
            }
            requestedIds.add(sku.id());
        }
        List<String> codes = skus.stream().map(NormalizedSku::skuCode).toList();
        List<ProductSku> conflicts = productSkuRepository.findBySkuCodeIn(codes).stream()
                .filter(sku -> !sku.getProduct().getId().equals(id))
                .toList();
        if (!conflicts.isEmpty()) {
            throw ApiException.conflict("SKU_CODE_EXISTS", "规格编码已存在: " + conflicts.getFirst().getSkuCode());
        }

        product.updateDetails(
                category,
                request.name().trim(),
                slug,
                normalizeDescription(request.description()),
                normalizeImageUrl(request.imageUrl()));

        List<ProductSku> toDisable = product.getSkus().stream()
                .filter(sku -> !requestedIds.contains(sku.getId()))
                .toList();
        for (ProductSku sku : toDisable) {
            product.disableSku(sku);
        }

        for (int index = 0; index < skus.size(); index++) {
            NormalizedSku sku = skus.get(index);
            int sortOrder = index * 10;
            if (sku.id() != null) {
                ProductSku existing = existingById.get(sku.id());
                boolean enabled = sku.enabled() == null ? existing.isEnabled() : sku.enabled();
                existing.changeSpec(sku.specLabel(), sku.priceCents(), enabled, sortOrder);
            } else {
                boolean enabled = sku.enabled() == null || sku.enabled();
                product.addSku(new ProductSku(product, sku.skuCode(), sku.specLabel(), sku.priceCents(), enabled, sortOrder));
            }
        }

        if (product.getStatus() == ProductStatus.PUBLISHED && !product.hasEnabledSku()) {
            throw ApiException.conflict("PRODUCT_NOT_PUBLISHABLE", "已上架商品至少需要一个启用的规格");
        }
        Product saved = productRepository.saveAndFlush(product);
        inventoryService.ensureStockRows(saved.getSkus());
        return CatalogMapper.toAdminProduct(saved);
    }

    @Transactional
    public AdminProductResponse publishProduct(Long id) {
        Product product = loadProduct(id);
        if (product.getStatus() == ProductStatus.PUBLISHED) {
            return CatalogMapper.toAdminProduct(product);
        }
        if (!product.hasEnabledSku()) {
            throw ApiException.conflict("PRODUCT_NOT_PUBLISHABLE", "上架前至少需要一个启用的规格");
        }
        product.publish(LocalDateTime.now(ZoneOffset.UTC));
        return CatalogMapper.toAdminProduct(productRepository.saveAndFlush(product));
    }

    @Transactional
    public AdminProductResponse unpublishProduct(Long id) {
        Product product = loadProduct(id);
        if (product.getStatus() == ProductStatus.PUBLISHED) {
            product.unpublish();
            productRepository.saveAndFlush(product);
        }
        return CatalogMapper.toAdminProduct(product);
    }

    private Product loadProduct(Long id) {
        return productRepository.findDetailById(id)
                .orElseThrow(() -> ApiException.notFound("PRODUCT_NOT_FOUND", "商品不存在: " + id));
    }

    private Category loadCategory(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("CATEGORY_NOT_FOUND", "分类不存在: " + id));
    }

    private List<NormalizedSku> normalizeSkus(List<SkuRequest> requests) {
        List<NormalizedSku> normalized = new ArrayList<>();
        Set<String> seenCodes = new LinkedHashSet<>();
        for (SkuRequest request : requests) {
            String code = request.skuCode().trim();
            if (!seenCodes.add(code)) {
                throw ApiException.conflict("SKU_CODE_DUPLICATE", "规格编码重复: " + code);
            }
            normalized.add(new NormalizedSku(
                    request.id(), code, request.specLabel().trim(), request.priceCents(), request.enabled()));
        }
        return normalized;
    }

    private String normalizeDescription(String description) {
        if (!StringUtils.hasText(description)) {
            return null;
        }
        return description.trim();
    }

    private String normalizeImageUrl(String imageUrl) {
        if (!StringUtils.hasText(imageUrl)) {
            return null;
        }
        String normalized = imageUrl.trim();
        if (!normalized.startsWith("/images/") && !normalized.startsWith("https://")) {
            throw ApiException.badRequest("INVALID_IMAGE_URL", "商品图片地址仅支持站内 /images/ 路径或 HTTPS 地址");
        }
        return normalized;
    }

    private record NormalizedSku(Long id, String skuCode, String specLabel, long priceCents, Boolean enabled) {
    }
}
