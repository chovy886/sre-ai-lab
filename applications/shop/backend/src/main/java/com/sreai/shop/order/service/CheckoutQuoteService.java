package com.sreai.shop.order.service;

import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.domain.ProductStatus;
import com.sreai.shop.catalog.repository.ProductSkuRepository;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.customer.domain.CustomerAddress;
import com.sreai.shop.customer.repository.CustomerAddressRepository;
import com.sreai.shop.inventory.domain.InventoryStock;
import com.sreai.shop.inventory.repository.InventoryStockRepository;
import com.sreai.shop.order.web.OrderDtos.CheckoutItemRequest;
import com.sreai.shop.order.web.OrderDtos.CheckoutLineResponse;
import com.sreai.shop.order.web.OrderDtos.CheckoutPreviewResponse;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class CheckoutQuoteService {

    private static final String CURRENCY = "CNY";

    private final CustomerAddressRepository customerAddressRepository;
    private final ProductSkuRepository productSkuRepository;
    private final InventoryStockRepository inventoryStockRepository;

    public CheckoutQuoteService(CustomerAddressRepository customerAddressRepository,
                                ProductSkuRepository productSkuRepository,
                                InventoryStockRepository inventoryStockRepository) {
        this.customerAddressRepository = customerAddressRepository;
        this.productSkuRepository = productSkuRepository;
        this.inventoryStockRepository = inventoryStockRepository;
    }

    public List<NormalizedLine> normalizeLines(List<CheckoutItemRequest> requests) {
        Map<Long, Integer> merged = new TreeMap<>();
        for (CheckoutItemRequest request : requests) {
            int quantity = merged.getOrDefault(request.skuId(), 0) + request.quantity();
            if (quantity > 99) {
                throw ApiException.badRequest("CART_QUANTITY_LIMIT", "合并后的单规格数量不能超过 99");
            }
            merged.put(request.skuId(), quantity);
        }
        if (merged.size() > 50) {
            throw ApiException.badRequest("ORDER_ITEM_LIMIT", "单笔订单最多包含 50 个规格");
        }
        return merged.entrySet().stream()
                .map(entry -> new NormalizedLine(entry.getKey(), entry.getValue()))
                .toList();
    }

    public CheckoutPreviewResponse preview(Long customerId, Long addressId, List<NormalizedLine> lines) {
        PreparedQuote quote = prepare(customerId, addressId, lines, false);
        return new CheckoutPreviewResponse(
                quote.address().getId(),
                quote.address().getVersion(),
                quote.lines(),
                quote.totalAmountCents(),
                CURRENCY,
                quote.fingerprint());
    }

    public PreparedQuote prepare(Long customerId, Long addressId, List<NormalizedLine> lines, boolean lockSkus) {
        CustomerAddress address = customerAddressRepository.findByIdAndCustomerId(addressId, customerId)
                .orElseThrow(() -> ApiException.notFound("ADDRESS_NOT_FOUND", "收货地址不存在: " + addressId));
        Set<Long> skuIds = lines.stream().map(NormalizedLine::skuId).collect(Collectors.toSet());
        List<ProductSku> lockedOrRead = lockSkus
                ? productSkuRepository.findAllDetailsForUpdateByIdIn(skuIds)
                : productSkuRepository.findAllDetailsByIdInOrderById(skuIds);
        Map<Long, ProductSku> skuById = lockedOrRead.stream()
                .collect(Collectors.toMap(ProductSku::getId, Function.identity(), (left, right) -> left, LinkedHashMap::new));
        if (skuById.size() != skuIds.size()) {
            Long missing = skuIds.stream().filter(id -> !skuById.containsKey(id)).findFirst().orElse(null);
            throw ApiException.notFound("SKU_NOT_FOUND", "商品规格不存在: " + missing);
        }

        // A checkout transaction must read stock under the same pessimistic lock used by reservation.
        // Reading it first and locking it later can leave MySQL's repeatable-read snapshot stale and
        // turn a valid last-unit rejection into an optimistic-lock failure.
        List<InventoryStock> stocks = lockSkus
                ? inventoryStockRepository.findAllForUpdateBySkuIdIn(skuIds)
                : inventoryStockRepository.findAllById(skuIds);
        Map<Long, InventoryStock> stockById = stocks.stream()
                .collect(Collectors.toMap(InventoryStock::getSkuId, Function.identity()));
        List<CheckoutLineResponse> responses = new ArrayList<>();
        long total = 0;
        for (NormalizedLine line : lines) {
            ProductSku sku = skuById.get(line.skuId());
            int available = stockById.containsKey(line.skuId()) ? stockById.get(line.skuId()).getAvailable() : 0;
            long lineTotal = Math.multiplyExact(sku.getPriceCents(), (long) line.quantity());
            total = Math.addExact(total, lineTotal);
            boolean purchasable = sku.isEnabled()
                    && sku.getProduct().getStatus() == ProductStatus.PUBLISHED
                    && available >= line.quantity();
            responses.add(new CheckoutLineResponse(
                    sku.getId(),
                    sku.getProduct().getId(),
                    sku.getProduct().getName(),
                    sku.getProduct().getSlug(),
                    sku.getProduct().getImageUrl(),
                    sku.getSkuCode(),
                    sku.getSpecLabel(),
                    sku.getPriceCents(),
                    line.quantity(),
                    lineTotal,
                    available,
                    purchasable));
        }
        String fingerprint = fingerprint(address, skuById, lines, total);
        return new PreparedQuote(address, skuById, List.copyOf(responses), total, fingerprint);
    }

    public String normalizedRequestHash(Long addressId, long expectedTotalCents, String quoteFingerprint,
                                        List<NormalizedLine> lines) {
        StringBuilder canonical = new StringBuilder("order:")
                .append(addressId).append('|')
                .append(expectedTotalCents).append('|')
                .append(quoteFingerprint);
        for (NormalizedLine line : lines) {
            canonical.append('|').append(line.skuId()).append(':').append(line.quantity());
        }
        return sha256(canonical.toString());
    }

    public String paymentRequestHash(Long orderId, String outcome, String providerReference) {
        return sha256("payment:" + orderId + "|" + outcome + "|"
                + (providerReference == null ? "" : providerReference.trim()));
    }

    private String fingerprint(CustomerAddress address, Map<Long, ProductSku> skuById,
                               List<NormalizedLine> lines, long total) {
        StringBuilder canonical = new StringBuilder("quote-v1|")
                .append(address.getId()).append('|')
                .append(address.getVersion()).append('|')
                .append(address.getRecipientName()).append('|')
                .append(address.getPhone()).append('|')
                .append(address.getProvince()).append('|')
                .append(address.getCity()).append('|')
                .append(address.getDistrict()).append('|')
                .append(address.getDetailAddress()).append('|')
                .append(total);
        for (NormalizedLine line : lines) {
            ProductSku sku = skuById.get(line.skuId());
            canonical.append("||")
                    .append(sku.getId()).append('|')
                    .append(sku.getProduct().getId()).append('|')
                    .append(sku.getProduct().getName()).append('|')
                    .append(sku.getProduct().getSlug()).append('|')
                    .append(sku.getProduct().getImageUrl() == null ? "" : sku.getProduct().getImageUrl()).append('|')
                    .append(sku.getProduct().getStatus()).append('|')
                    .append(sku.getSkuCode()).append('|')
                    .append(sku.getSpecLabel()).append('|')
                    .append(sku.getPriceCents()).append('|')
                    .append(sku.isEnabled()).append('|')
                    .append(line.quantity());
        }
        return sha256(canonical.toString());
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    public record NormalizedLine(Long skuId, int quantity) {
    }

    public record PreparedQuote(
            CustomerAddress address,
            Map<Long, ProductSku> skuById,
            List<CheckoutLineResponse> lines,
            long totalAmountCents,
            String fingerprint) {
    }
}
