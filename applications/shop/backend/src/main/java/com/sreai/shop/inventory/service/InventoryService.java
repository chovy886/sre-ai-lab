package com.sreai.shop.inventory.service;

import com.sreai.shop.audit.service.AuditService;
import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.repository.ProductSkuRepository;
import com.sreai.shop.common.web.ApiException;
import com.sreai.shop.inventory.domain.InventoryMovement;
import com.sreai.shop.inventory.domain.InventoryStock;
import com.sreai.shop.inventory.repository.InventoryMovementRepository;
import com.sreai.shop.inventory.repository.InventoryStockRepository;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryAdjustmentRequest;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryAdjustmentResponse;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryRowResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class InventoryService {

    private static final long MAX_AVAILABLE_STOCK = 1_000_000_000L;

    private final ProductSkuRepository productSkuRepository;
    private final InventoryStockRepository inventoryStockRepository;
    private final InventoryMovementRepository inventoryMovementRepository;
    private final AuditService auditService;

    public InventoryService(ProductSkuRepository productSkuRepository,
                            InventoryStockRepository inventoryStockRepository,
                            InventoryMovementRepository inventoryMovementRepository,
                            AuditService auditService) {
        this.productSkuRepository = productSkuRepository;
        this.inventoryStockRepository = inventoryStockRepository;
        this.inventoryMovementRepository = inventoryMovementRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<InventoryRowResponse> listInventory() {
        List<ProductSku> skus = productSkuRepository.findAllWithProductOrderByProductId();
        Set<Long> skuIds = skus.stream().map(ProductSku::getId).collect(Collectors.toSet());
        Map<Long, InventoryStock> stocks = inventoryStockRepository.findAllById(skuIds).stream()
                .collect(Collectors.toMap(InventoryStock::getSkuId, Function.identity()));
        return skus.stream().map(sku -> {
            InventoryStock stock = stocks.get(sku.getId());
            return new InventoryRowResponse(
                    sku.getId(),
                    sku.getProduct().getId(),
                    sku.getProduct().getName(),
                    sku.getSkuCode(),
                    sku.getSpecLabel(),
                    sku.getPriceCents(),
                    sku.isEnabled(),
                    sku.getProduct().getStatus().name(),
                    stock == null ? 0 : stock.getAvailable(),
                    stock == null ? 0 : stock.getReserved(),
                    stock == null ? null : toInstant(stock.getUpdatedAt()));
        }).toList();
    }

    @Transactional
    public InventoryAdjustmentResponse adjust(Long skuId, InventoryAdjustmentRequest request, String operatorId) {
        String requestNo = request.requestNo().trim();
        int delta = request.quantityDelta();
        String reason = request.reason().trim();
        if (delta == 0) {
            throw ApiException.badRequest("INVALID_STOCK_DELTA", "库存调整增量不能为 0");
        }

        Optional<InventoryMovement> known = inventoryMovementRepository.findByRequestNo(requestNo);
        if (known.isPresent()) {
            return replay(known.get(), skuId, delta, reason, operatorId);
        }

        ProductSku sku = productSkuRepository.findDetailById(skuId)
                .orElseThrow(() -> ApiException.notFound("SKU_NOT_FOUND", "商品规格不存在: " + skuId));
        InventoryStock stock = inventoryStockRepository.findForUpdate(sku.getId())
                .orElseGet(() -> inventoryStockRepository.saveAndFlush(new InventoryStock(sku.getId())));

        Optional<InventoryMovement> afterLock = inventoryMovementRepository.findByRequestNo(requestNo);
        if (afterLock.isPresent()) {
            return replay(afterLock.get(), skuId, delta, reason, operatorId);
        }

        int before = stock.getAvailable();
        long calculated = (long) before + delta;
        if (calculated < 0) {
            throw ApiException.conflict("INSUFFICIENT_STOCK", "可用库存不足，当前仅剩 " + before);
        }
        if (calculated > MAX_AVAILABLE_STOCK) {
            throw ApiException.conflict("STOCK_LIMIT_EXCEEDED", "可用库存超过单 SKU 上限");
        }
        stock.changeAvailable(delta);
        InventoryMovement movement = new InventoryMovement(
                sku.getId(),
                delta,
                before,
                Math.toIntExact(calculated),
                stock.getReserved(),
                requestNo,
                operatorId,
                reason);
        inventoryStockRepository.saveAndFlush(stock);
        inventoryMovementRepository.saveAndFlush(movement);
        auditService.record(
                "ADMIN",
                operatorId,
                "INVENTORY_ADJUSTED",
                "SKU",
                sku.getId(),
                "库存 " + before + " → " + calculated + "，请求号 " + requestNo + "，原因：" + reason);
        return toResponse(movement);
    }

    @Transactional
    public void reserve(Long skuId, int quantity, String requestNo, String customerId, String orderNo) {
        InventoryStock stock = inventoryStockRepository.findForUpdate(skuId)
                .orElseThrow(() -> ApiException.conflict("STOCK_NOT_INITIALIZED", "商品规格库存尚未初始化"));
        int availableBefore = stock.getAvailable();
        int reservedBefore = stock.getReserved();
        if (availableBefore < quantity) {
            throw ApiException.conflict("STOCK_INSUFFICIENT", "商品库存不足，当前可用 " + availableBefore);
        }
        try {
            stock.reserve(quantity);
        } catch (IllegalStateException ex) {
            throw ApiException.conflict("STOCK_INSUFFICIENT", "商品库存不足");
        }
        InventoryMovement movement = new InventoryMovement(
                skuId,
                "ORDER_RESERVED",
                -quantity,
                quantity,
                availableBefore,
                stock.getAvailable(),
                Math.addExact(reservedBefore, quantity),
                requestNo,
                "CUSTOMER",
                customerId,
                "订单 " + orderNo + " 预占库存");
        inventoryStockRepository.saveAndFlush(stock);
        inventoryMovementRepository.saveAndFlush(movement);
    }

    @Transactional
    public void consumeReservation(Long skuId, int quantity, String requestNo,
                                   String customerId, String orderNo) {
        InventoryStock stock = inventoryStockRepository.findForUpdate(skuId)
                .orElseThrow(() -> ApiException.conflict("STOCK_NOT_INITIALIZED", "商品规格库存尚未初始化"));
        int availableBefore = stock.getAvailable();
        int reservedBefore = stock.getReserved();
        try {
            stock.consumeReserved(quantity);
        } catch (IllegalStateException ex) {
            throw ApiException.conflict("INVENTORY_RESERVATION_MISMATCH", "库存预留与订单数量不一致");
        }
        InventoryMovement movement = new InventoryMovement(
                skuId,
                "ORDER_CONSUMED",
                0,
                -quantity,
                availableBefore,
                stock.getAvailable(),
                stock.getReserved(),
                requestNo,
                "CUSTOMER",
                customerId,
                "订单 " + orderNo + " 支付消耗预留");
        inventoryStockRepository.saveAndFlush(stock);
        inventoryMovementRepository.saveAndFlush(movement);
    }

    @Transactional
    public void releaseReservation(Long skuId, int quantity, String requestNo,
                                   String customerId, String orderNo, String reason) {
        InventoryStock stock = inventoryStockRepository.findForUpdate(skuId)
                .orElseThrow(() -> ApiException.conflict("STOCK_NOT_INITIALIZED", "商品规格库存尚未初始化"));
        int availableBefore = stock.getAvailable();
        int reservedBefore = stock.getReserved();
        try {
            stock.releaseReserved(quantity);
        } catch (IllegalStateException ex) {
            throw ApiException.conflict("INVENTORY_RESERVATION_MISMATCH", "库存预留与订单数量不一致");
        }
        InventoryMovement movement = new InventoryMovement(
                skuId,
                "ORDER_RELEASED",
                quantity,
                -quantity,
                availableBefore,
                stock.getAvailable(),
                stock.getReserved(),
                requestNo,
                "CUSTOMER",
                customerId,
                "订单 " + orderNo + " " + reason);
        inventoryStockRepository.saveAndFlush(stock);
        inventoryMovementRepository.saveAndFlush(movement);
    }

    @Transactional
    public void restockRefund(Long skuId, int quantity, String requestNo,
                              String operatorId, String orderNo) {
        if (quantity < 1) {
            throw ApiException.badRequest("INVALID_REFUND_QUANTITY", "退款回补数量必须为正数");
        }
        InventoryStock stock = inventoryStockRepository.findForUpdate(skuId)
                .orElseThrow(() -> ApiException.conflict("STOCK_NOT_INITIALIZED", "商品规格库存尚未初始化"));
        Optional<InventoryMovement> known = inventoryMovementRepository.findByRequestNo(requestNo);
        if (known.isPresent()) {
            InventoryMovement movement = known.get();
            if ("REFUND_RESTOCK".equals(movement.getMovementType())
                    && movement.getSkuId().equals(skuId)
                    && movement.getAvailableDelta() == quantity) {
                return;
            }
            throw ApiException.conflict("REFUND_RESTOCK_CONFLICT", "退款回补请求号已被不同内容使用");
        }
        int before = stock.getAvailable();
        long calculated = (long) before + quantity;
        if (calculated > MAX_AVAILABLE_STOCK) {
            throw ApiException.conflict("STOCK_LIMIT_EXCEEDED", "退款回补后库存超过单 SKU 上限");
        }
        stock.changeAvailable(quantity);
        InventoryMovement movement = new InventoryMovement(
                skuId,
                "REFUND_RESTOCK",
                quantity,
                0,
                before,
                Math.toIntExact(calculated),
                stock.getReserved(),
                requestNo,
                "ADMIN",
                operatorId,
                "订单 " + orderNo + " 全额退款回补可售库存");
        inventoryStockRepository.saveAndFlush(stock);
        inventoryMovementRepository.saveAndFlush(movement);
    }

    @Transactional
    public void ensureStockRows(List<ProductSku> skus) {
        Set<Long> skuIds = skus.stream()
                .map(ProductSku::getId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toCollection(HashSet::new));
        if (skuIds.isEmpty()) {
            return;
        }
        Set<Long> existing = inventoryStockRepository.findAllById(skuIds).stream()
                .map(InventoryStock::getSkuId)
                .collect(Collectors.toSet());
        List<InventoryStock> created = skuIds.stream()
                .filter(skuId -> !existing.contains(skuId))
                .map(InventoryStock::new)
                .toList();
        if (!created.isEmpty()) {
            inventoryStockRepository.saveAll(created);
        }
    }

    private InventoryAdjustmentResponse replay(InventoryMovement movement, Long skuId, int delta,
                                               String reason, String operatorId) {
        if (!movement.getSkuId().equals(skuId)
                || movement.getAvailableDelta() != delta
                || !movement.getReason().equals(reason)
                || !movement.getOperatorId().equals(operatorId)) {
            throw ApiException.conflict("ADJUSTMENT_REQUEST_CONFLICT", "调整请求号已被不同内容使用");
        }
        return toResponse(movement);
    }

    private InventoryAdjustmentResponse toResponse(InventoryMovement movement) {
        return new InventoryAdjustmentResponse(
                movement.getSkuId(),
                movement.getAvailableBefore(),
                movement.getAvailableDelta(),
                movement.getAvailableAfter(),
                movement.getReservedAfter(),
                movement.getRequestNo(),
                movement.getOperatorId(),
                movement.getReason(),
                toInstant(movement.getCreatedAt()));
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
