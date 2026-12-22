package com.sreai.shop;

import com.sreai.shop.catalog.domain.Category;
import com.sreai.shop.catalog.repository.CategoryRepository;
import com.sreai.shop.catalog.service.CatalogService;
import com.sreai.shop.catalog.service.StoreCatalogService;
import com.sreai.shop.catalog.web.CatalogDtos.AdminProductResponse;
import com.sreai.shop.catalog.web.CatalogDtos.ProductRequest;
import com.sreai.shop.catalog.web.CatalogDtos.SkuRequest;
import com.sreai.shop.catalog.web.CatalogDtos.StoreProductCard;
import com.sreai.shop.cart.service.CartService;
import com.sreai.shop.cart.web.CartDtos.CartMutationRequest;
import com.sreai.shop.customer.domain.CustomerAccount;
import com.sreai.shop.customer.repository.CustomerAccountRepository;
import com.sreai.shop.customer.service.CustomerAddressService;
import com.sreai.shop.customer.service.CustomerAuthService;
import com.sreai.shop.customer.web.CustomerDtos.AddressRequest;
import com.sreai.shop.inventory.service.InventoryService;
import com.sreai.shop.inventory.web.InventoryDtos.InventoryAdjustmentRequest;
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
                "--management.server.port=0",
                "--spring.datasource.url=" + dbUrl,
                "--spring.datasource.driver-class-name=org.h2.Driver",
                "--spring.datasource.username=sa",
                "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate",
                "--shop.admin.username=admin",
                "--shop.admin.password=restart-admin-password"
        };

        long productId;
        long skuId;
        long customerId;
        long addressId;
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
            skuId = created.skus().getFirst().id();
            catalogService.publishProduct(productId);

            first.getBean(InventoryService.class).adjust(
                    skuId,
                    new InventoryAdjustmentRequest("restart-stock-001", 7, "重启持久化入库"),
                    "env-admin");

            CustomerAuthService.CustomerIdentity identity = first.getBean(CustomerAuthService.class)
                    .register("restart-buyer", "restart-buyer-password");
            customerId = identity.id();
            addressId = first.getBean(CustomerAddressService.class).create(
                    customerId,
                    new AddressRequest(
                            "重启买家",
                            "13800000000",
                            "上海市",
                            "上海市",
                            "浦东新区",
                            "持久化路 1 号",
                            null)).id();
            first.getBean(CartService.class).addItem(customerId, new CartMutationRequest(skuId, 2));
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
            assertThat(storeCatalogService.getProduct("restart-proof-product").skus().getFirst().availableStock())
                    .isEqualTo(7);

            CustomerAccount retainedAccount = second.getBean(CustomerAccountRepository.class)
                    .findById(customerId)
                    .orElseThrow();
            assertThat(retainedAccount.getUsername()).isEqualTo("restart-buyer");
            assertThat(retainedAccount.getPasswordHash()).isNotEqualTo("restart-buyer-password").startsWith("$2");

            assertThat(second.getBean(CustomerAddressService.class).list(customerId))
                    .singleElement()
                    .satisfies(address -> {
                        assertThat(address.id()).isEqualTo(addressId);
                        assertThat(address.recipientName()).isEqualTo("重启买家");
                    });
            assertThat(second.getBean(CartService.class).getCart(customerId))
                    .satisfies(cart -> {
                        assertThat(cart.totalQuantity()).isEqualTo(2);
                        assertThat(cart.items()).singleElement().satisfies(item -> {
                            assertThat(item.skuId()).isEqualTo(skuId);
                            assertThat(item.quantity()).isEqualTo(2);
                            assertThat(item.availableStock()).isEqualTo(7);
                        });
                    });
            assertThat(second.getBean(InventoryService.class).listInventory())
                    .filteredOn(row -> row.skuId().equals(skuId))
                    .singleElement()
                    .satisfies(row -> {
                        assertThat(row.available()).isEqualTo(7);
                        assertThat(row.reserved()).isZero();
                    });
        }
    }

    private ConfigurableApplicationContext start(String[] args) {
        return new SpringApplicationBuilder(ShopApplication.class)
                .web(WebApplicationType.SERVLET)
                .run(args);
    }
}
