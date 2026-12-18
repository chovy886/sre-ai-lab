package com.sreai.shop.catalog.web;

import com.sreai.shop.catalog.service.StoreCatalogService;
import com.sreai.shop.catalog.web.CatalogDtos.StoreCategoryResponse;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductCard;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/store")
public class StoreCatalogController {

    private final StoreCatalogService storeCatalogService;

    public StoreCatalogController(StoreCatalogService storeCatalogService) {
        this.storeCatalogService = storeCatalogService;
    }

    @GetMapping("/categories")
    public List<StoreCategoryResponse> listCategories() {
        return storeCatalogService.listCategories();
    }

    @GetMapping("/products")
    public List<StoreProductCard> listProducts(@RequestParam(required = false) String category) {
        return storeCatalogService.listProducts(category);
    }

    @GetMapping("/products/{slug}")
    public StoreProductDetail getProduct(@PathVariable String slug) {
        return storeCatalogService.getProduct(slug);
    }
}
