package com.sreai.shop.cart.service;

import com.sreai.shop.cart.domain.CartItem;
import com.sreai.shop.cart.repository.CartItemRepository;
import com.sreai.shop.cart.web.CartDtos.CartItemResponse;
import com.sreai.shop.cart.web.CartDtos.CartMutationRequest;
import com.sreai.shop.cart.web.CartDtos.CartResponse;
import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.domain.ProductStatus;
import com.sreai.shop.catalog.repository.ProductSkuRepository;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import com.sreai.shop.inventory.domain.InventoryStock;
import com.sreai.shop.inventory.repository.InventoryStockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CartService {

    private static final int MAX_QUANTITY = 99;

    private final CartItemRepository cartItemRepository;
    private final CustomerAccountRepository customerAccountRepository;
    private final ProductSkuRepository productSkuRepository;
    private final InventoryStockRepository inventoryStockRepository;

    public CartService(CartItemRepository cartItemRepository,
                       CustomerAccountRepository customerAccountRepository,
                       ProductSkuRepository productSkuRepository,
                       InventoryStockRepository inventoryStockRepository) {
        this.cartItemRepository = cartItemRepository;
        this.customerAccountRepository = customerAccountRepository;
        this.productSkuRepository = productSkuRepository;
        this.inventoryStockRepository = inventoryStockRepository;
    }

    @Transactional(readOnly = true)
    public CartResponse getCart(Long customerId) {
        List<CartItem> items = cartItemRepository.findAllDetailedByCustomerId(customerId);
        Map<Long, InventoryStock> stocks = inventoryStockRepository.findAllById(
                        items.stream().map(item -> item.getSku().getId()).toList())
                .stream()
                .collect(Collectors.toMap(InventoryStock::getSkuId, Function.identity()));
        List<CartItemResponse> responses = items.stream()
                .map(item -> toResponse(item, stocks.get(item.getSku().getId())))
                .toList();
        int totalQuantity = responses.stream().mapToInt(CartItemResponse::quantity).sum();
        long totalPrice = responses.stream().mapToLong(CartItemResponse::lineTotalCents).sum();
        return new CartResponse(responses, totalQuantity, totalPrice);
    }

    @Transactional
    public CartResponse addItem(Long customerId, CartMutationRequest request) {
        ProductSku sku = loadPurchasableSku(request.skuId());
        CartItem existing = cartItemRepository.findForUpdate(customerId, sku.getId()).orElse(null);
        if (existing != null) {
            int quantity = existing.getQuantity() + request.quantity();
            if (quantity > MAX_QUANTITY) {
                throw ApiException.badRequest("CART_QUANTITY_LIMIT", "单个规格数量不能超过 " + MAX_QUANTITY);
            }
            existing.changeQuantity(quantity);
            cartItemRepository.saveAndFlush(existing);
        } else {
            CustomerAccount customer = customerAccountRepository.findById(customerId)
                    .orElseThrow(() -> ApiException.notFound("CUSTOMER_NOT_FOUND", "买家账号不存在"));
            cartItemRepository.saveAndFlush(new CartItem(customer, sku, request.quantity()));
        }
        return getCart(customerId);
    }

    @Transactional
    public CartResponse updateItem(Long customerId, Long skuId, int quantity) {
        CartItem item = cartItemRepository.findForUpdate(customerId, skuId)
                .orElseThrow(() -> ApiException.notFound("CART_ITEM_NOT_FOUND", "购物车中没有该规格"));
        ensurePurchasable(item.getSku());
        item.changeQuantity(quantity);
        cartItemRepository.saveAndFlush(item);
        return getCart(customerId);
    }

    @Transactional
    public CartResponse removeItem(Long customerId, Long skuId) {
        CartItem item = cartItemRepository.findDetailedByCustomerIdAndSkuId(customerId, skuId)
                .orElseThrow(() -> ApiException.notFound("CART_ITEM_NOT_FOUND", "购物车中没有该规格"));
        cartItemRepository.delete(item);
        cartItemRepository.flush();
        return getCart(customerId);
    }

    /**
     * Removes only the quantities purchased by an order. Rows are locked in SKU order and quantities are
     * re-read under the lock, so stock checks outside this class never overwrite cart changes made by another
     * request. A missing row is deliberately ignored: the buyer may have removed it before checkout committed.
     */
    @Transactional
    public void clearPurchasedItems(Long customerId, Map<Long, Integer> purchasedBySku) {
        for (Map.Entry<Long, Integer> purchase : new TreeMap<>(purchasedBySku).entrySet()) {
            CartItem item = cartItemRepository.findForUpdate(customerId, purchase.getKey()).orElse(null);
            if (item == null) {
                continue;
            }
            if (item.getQuantity() <= purchase.getValue()) {
                cartItemRepository.delete(item);
            } else {
                item.changeQuantity(item.getQuantity() - purchase.getValue());
                cartItemRepository.save(item);
            }
        }
        cartItemRepository.flush();
    }

    private ProductSku loadPurchasableSku(Long skuId) {
        ProductSku sku = productSkuRepository.findDetailById(skuId)
                .orElseThrow(() -> ApiException.notFound("SKU_NOT_FOUND", "商品规格不存在: " + skuId));
        ensurePurchasable(sku);
        return sku;
    }

    private void ensurePurchasable(ProductSku sku) {
        if (!sku.isEnabled() || sku.getProduct().getStatus() != ProductStatus.PUBLISHED) {
            throw ApiException.conflict("SKU_UNAVAILABLE", "该商品规格已停用或商品已下架");
        }
    }

    private CartItemResponse toResponse(CartItem item, InventoryStock stock) {
        ProductSku sku = item.getSku();
        int available = stock == null ? 0 : stock.getAvailable();
        int reserved = stock == null ? 0 : stock.getReserved();
        boolean purchasable = sku.isEnabled() && sku.getProduct().getStatus() == ProductStatus.PUBLISHED;
        return new CartItemResponse(
                item.getId(),
                sku.getId(),
                sku.getProduct().getId(),
                sku.getProduct().getName(),
                sku.getProduct().getSlug(),
                sku.getProduct().getImageUrl(),
                sku.getSkuCode(),
                sku.getSpecLabel(),
                sku.getPriceCents(),
                item.getQuantity(),
                Math.multiplyExact(sku.getPriceCents(), (long) item.getQuantity()),
                available,
                reserved,
                purchasable,
                purchasable && available >= item.getQuantity());
    }
}
