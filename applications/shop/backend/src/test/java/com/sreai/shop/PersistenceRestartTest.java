package com.sreai.shop;

import com.sreai.shop.catalog.domain.Category;
import com.sreai.shop.catalog.repository.CategoryRepository;
import com.sreai.shop.catalog.service.CatalogService;
import com.sreai.shop.catalog.service.StoreCatalogService;
import com.sreai.shop.catalog.web.CatalogDtos.AdminProductResponse;
import com.sreai.shop.catalog.web.CatalogDtos.ProductRequest;
import com.sreai.shop.catalog.web.CatalogDtos.SkuRequest;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductCard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PersistenceRestartTest {

    @TempDir
    Path tempDir;

    @Test
    void publishedProductSurvivesApplicationRestart() {
        String dbUrl = "jdbc:h2:file:" + tempDir.resolve("shop-restart").toAbsolutePath().toString().replace('\\', '/')
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE";
        String[] args = {
                "--server.port=0",
                "--spring.datasource.url=" + dbUrl,
                "--spring.datasource.driver-class-name=org.h2.Driver",
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate",
                "--shop.admin.username=admin",
                "--shop.admin.password=restart-admin-password"
        };

        long productId;
        try (ConfigurableApplicationContext first = start(args)) {
            CatalogService catalogService = first.getBean(CatalogService.class);
            Category digital = first.getBean(CategoryRepository.class)
                    .findAllByOrderBySortOrderAscIdAsc().stream()
                    .filter(category -> category.getSlug().equals("digital"))
                    .findFirst()
                    .orElseThrow();
            AdminProductResponse created = catalogService.createProduct(new ProductRequest(
                    digital.getId(),
                    "重启持久化验证商品",
                    "restart-proof-product",
                    "第一次启动时创建并上架",
                    null,
                    List.of(new SkuRequest(null, "RESTART-1", "标准版", 12900L, true))));
            productId = created.id();
            catalogService.publishProduct(productId);
        }

        try (ConfigurableApplicationContext second = start(args)) {
            StoreCatalogService storeCatalogService = second.getBean(StoreCatalogService.class);
            List<StoreProductCard> products = storeCatalogService.listProducts(null);
            assertThat(products).anySatisfy(card -> {
                assertThat(card.id()).isEqualTo(productId);
                assertThat(card.slug()).isEqualTo("restart-proof-product");
                assertThat(card.minPriceCents()).isEqualTo(12900L);
                assertThat(card.skuCount()).isEqualTo(1);
            });
            assertThat(storeCatalogService.getProduct("restart-proof-product").skus())
                    .extracting(sku -> sku.specLabel())
                    .containsExactly("标准版");
        }
    }

    private ConfigurableApplicationContext start(String[] args) {
        return new SpringApplicationBuilder(ShopApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(args);
    }
}
