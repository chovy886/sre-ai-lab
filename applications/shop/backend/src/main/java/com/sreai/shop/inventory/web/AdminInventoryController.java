package com.sreai.shop.inventory.web;

import com.sreai.shop.auth.ShopPrincipal;
import com.sreai.shop.inventory.service.InventoryService;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryAdjustmentRequest;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryAdjustmentResponse;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryRowResponse;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/inventory")
public class AdminInventoryController {

    private final InventoryService inventoryService;

    public AdminInventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    public List<InventoryRowResponse> list() {
        return inventoryService.listInventory();
    }

    @PostMapping("/{skuId}/adjustments")
    public InventoryAdjustmentResponse adjust(
            @PathVariable Long skuId,
            @Valid @RequestBody InventoryAdjustmentRequest request,
            @AuthenticationPrincipal ShopPrincipal principal) {
        return inventoryService.adjust(skuId, request, principal.username());
    }
}
