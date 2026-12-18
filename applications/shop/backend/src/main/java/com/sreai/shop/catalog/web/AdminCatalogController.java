package com.sreai.shop.catalog.web;

import com.sreai.shop.catalog.service.CatalogService;
import com.sreai.shop.catalog.web.CatalogDtos.AdminProductResponse;
import com.sreai.shop.catalog.web.CatalogDtos.CategoryRequest;
import com.sreai.shop.catalog.web.CatalogDtos.CategoryResponse;
import com.sreai.shop.catalog.web.CatalogDtos.ProductRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminCatalogController {

    private final CatalogService catalogService;

    public AdminCatalogController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/categories")
    public List<CategoryResponse> listCategories() {
        return catalogService.listCategories();
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse createCategory(@Valid @RequestBody CategoryRequest request) {
        return catalogService.createCategory(request);
    }

    @GetMapping("/products")
    public List<AdminProductResponse> listProducts() {
        return catalogService.listProducts();
    }

    @GetMapping("/products/{id}")
    public AdminProductResponse getProduct(@PathVariable Long id) {
        return catalogService.getProduct(id);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminProductResponse createProduct(@Valid @RequestBody ProductRequest request) {
        return catalogService.createProduct(request);
    }

    @PutMapping("/products/{id}")
    public AdminProductResponse updateProduct(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return catalogService.updateProduct(id, request);
    }

    @PostMapping("/products/{id}/publish")
    public AdminProductResponse publishProduct(@PathVariable Long id) {
        return catalogService.publishProduct(id);
    }

    @PostMapping("/products/{id}/unpublish")
    public AdminProductResponse unpublishProduct(@PathVariable Long id) {
        return catalogService.unpublishProduct(id);
    }
}
