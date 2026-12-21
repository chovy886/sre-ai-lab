package com.sreai.shop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sreai.shop.catalog.domain.Category;
import com.sreai.shop.catalog.repository.CategoryRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Sql(statements = {
        "DELETE FROM payment_attempt",
        "DELETE FROM idempotency_record",
        "DELETE FROM inventory_reservation",
        "DELETE FROM order_item",
        "DELETE FROM shop_order",
        "DELETE FROM inventory_movement",
        "DELETE FROM cart_item",
        "DELETE FROM inventory_stock",
        "DELETE FROM product_sku",
        "DELETE FROM product",
        "DELETE FROM category WHERE slug NOT IN ('digital', 'home', 'fashion')"
}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class CatalogFlowIntegrationTest {

    private static final String ADMIN_PASSWORD = "test-admin-password";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CategoryRepository categoryRepository;

    private Long digitalCategoryId;

    @BeforeEach
    void setUp() {
        digitalCategoryId = categoryRepository.findAllByOrderBySortOrderAscIdAsc().stream()
                .filter(category -> category.getSlug().equals("digital"))
                .map(Category::getId)
                .findFirst()
                .orElseThrow();
    }

    @Test
    void adminLoginThenCreatePublishAndUnpublishProduct() throws Exception {
        mockMvc.perform(get("/api/store/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].slug").value("digital"))
                .andExpect(jsonPath("$[1].slug").value("home"))
                .andExpect(jsonPath("$[2].slug").value("fashion"));

        mockMvc.perform(get("/api/admin/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

        mockMvc.perform(post("/api/admin/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(ADMIN_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        mockMvc.perform(post("/api/admin/auth/login")
                        .with(csrfPost())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody("wrong-password")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));

        AdminSession admin = login();
        mockMvc.perform(get("/api/admin/auth/me").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.authenticated").value(true));

        long productId = createProduct(admin, "aurora-x1", "极光手机 X1", "AURORA-X1-256", "曜石黑 / 256GB", 399900L);

        mockMvc.perform(get("/api/store/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/store/products/aurora-x1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));

        mockMvc.perform(adminPost("/api/admin/products/" + productId + "/publish", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.publishedAt").isNotEmpty());

        mockMvc.perform(get("/api/store/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].slug").value("aurora-x1"))
                .andExpect(jsonPath("$[0].categorySlug").value("digital"))
                .andExpect(jsonPath("$[0].minPriceCents").value(399900))
                .andExpect(jsonPath("$[0].maxPriceCents").value(399900))
                .andExpect(jsonPath("$[0].skuCount").value(1));

        mockMvc.perform(get("/api/store/products/aurora-x1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("极光手机 X1"))
                .andExpect(jsonPath("$.description").value("首款演示商品"))
                .andExpect(jsonPath("$.imageUrl").value("/images/products/demo.webp"))
                .andExpect(jsonPath("$.skus[0].specLabel").value("曜石黑 / 256GB"))
                .andExpect(jsonPath("$.skus[0].priceCents").value(399900));

        mockMvc.perform(get("/api/store/products").param("category", "digital"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/api/store/products").param("category", "home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        mockMvc.perform(adminPost("/api/admin/products/" + productId + "/publish", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        mockMvc.perform(adminPost("/api/admin/products/" + productId + "/unpublish", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.publishedAt").value(org.hamcrest.Matchers.nullValue()));

        mockMvc.perform(get("/api/store/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/store/products/aurora-x1"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/admin/products").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.slug == 'aurora-x1')].status")
                        .value(org.hamcrest.Matchers.contains("DRAFT")));

        mockMvc.perform(adminPost("/api/admin/auth/logout", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(false));
    }

    @Test
    void duplicateSlugSkuCodeAndValidationAreRejected() throws Exception {
        AdminSession admin = login();
        long productId = createProduct(admin, "aurora-x1", "极光手机 X1", "AURORA-X1-256", "曜石黑 / 256GB", 399900L);

        mockMvc.perform(adminPost("/api/admin/products", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("aurora-x1", "另一个商品", "OTHER-SKU-1", "标准版", 100L, true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_SLUG_EXISTS"));

        mockMvc.perform(adminPost("/api/admin/products", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody("aurora-x2", "另一个商品", "AURORA-X1-256", "标准版", 100L, true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SKU_CODE_EXISTS"));

        mockMvc.perform(adminPost("/api/admin/products", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": %d, "name": "", "slug": "Bad Slug", "skus": [
                                  {"skuCode": "BAD SKU", "specLabel": "", "priceCents": -1}
                                ]}
                                """.formatted(digitalCategoryId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fields.name").isNotEmpty())
                .andExpect(jsonPath("$.error.fields.slug").isNotEmpty())
                .andExpect(jsonPath("$.error.fields['skus[0].priceCents']").isNotEmpty());

        mockMvc.perform(adminPost("/api/admin/products", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": 999999, "name": "未知分类商品", "slug": "no-category",
                                 "skus": [{"skuCode": "NO-CAT-1", "specLabel": "默认", "priceCents": 1000}]}
                                """.formatted()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_NOT_FOUND"));

        mockMvc.perform(put("/api/admin/products/" + productId).session(admin.session())
                        .cookie(admin.csrf()).header("X-XSRF-TOKEN", admin.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": %d, "name": "改名", "slug": "aurora-x1",
                                 "skus": [{"id": 999999, "skuCode": "AURORA-X1-256", "specLabel": "曜石黑 / 256GB", "priceCents": 399900}]}
                                """.formatted(digitalCategoryId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("SKU_NOT_IN_PRODUCT"));

        mockMvc.perform(delete("/api/admin/products/" + productId).session(admin.session())
                        .cookie(admin.csrf()).header("X-XSRF-TOKEN", admin.csrf().getValue()))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void publishRequiresEnabledSkuAndStorefrontHidesDisabledSkus() throws Exception {
        AdminSession admin = login();
        long disabledOnlyId = createProduct(admin, "hidden-draft", "未上架商品", "HIDDEN-1", "默认", 9900L, false);

        mockMvc.perform(adminPost("/api/admin/products/" + disabledOnlyId + "/publish", admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_PUBLISHABLE"));

        MvcResult created = mockMvc.perform(adminPost("/api/admin/products", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": %d, "name": "多规格水杯", "slug": "travel-cup-500", "description": "演示多规格",
                                 "skus": [
                                   {"skuCode": "CUP-500-BLACK", "specLabel": "曜石黑 / 500ml", "priceCents": 5900, "enabled": true},
                                   {"skuCode": "CUP-500-WHITE", "specLabel": "云朵白 / 500ml", "priceCents": 6300, "enabled": true}
                                 ]}
                                """.formatted(digitalCategoryId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode product = objectMapper.readTree(created.getResponse().getContentAsString());
        long productId = product.get("id").asLong();
        long blackSkuId = product.get("skus").get(0).get("id").asLong();

        mockMvc.perform(adminPost("/api/admin/products/" + productId + "/publish", admin))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/store/products/travel-cup-500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus.length()").value(2));

        String disableWhite = """
                {"categoryId": %d, "name": "多规格水杯", "slug": "travel-cup-500", "description": "演示多规格",
                 "skus": [
                   {"id": %d, "skuCode": "CUP-500-BLACK", "specLabel": "曜石黑 / 500ml", "priceCents": 5900},
                   {"id": %d, "skuCode": "CUP-500-WHITE", "specLabel": "云朵白 / 500ml", "priceCents": 6300, "enabled": false}
                 ]}
                """;
        String disableBlack = """
                {"categoryId": %d, "name": "多规格水杯", "slug": "travel-cup-500", "description": "演示多规格",
                 "skus": [
                   {"id": %d, "skuCode": "CUP-500-BLACK", "specLabel": "曜石黑 / 500ml", "priceCents": 5900, "enabled": false},
                   {"id": %d, "skuCode": "CUP-500-WHITE", "specLabel": "云朵白 / 500ml", "priceCents": 6300, "enabled": false}
                 ]}
                """;
        MvcResult beforeUpdate = mockMvc.perform(get("/api/admin/products/" + productId).session(admin.session()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode skus = objectMapper.readTree(beforeUpdate.getResponse().getContentAsString()).get("skus");
        long whiteSkuId = skus.get(0).get("id").asLong() == blackSkuId
                ? skus.get(1).get("id").asLong()
                : skus.get(0).get("id").asLong();

        mockMvc.perform(put("/api/admin/products/" + productId).session(admin.session())
                        .cookie(admin.csrf()).header("X-XSRF-TOKEN", admin.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(disableWhite.formatted(digitalCategoryId, blackSkuId, whiteSkuId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.skus.length()").value(2));

        mockMvc.perform(get("/api/store/products/travel-cup-500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus.length()").value(1))
                .andExpect(jsonPath("$.skus[0].specLabel").value("曜石黑 / 500ml"));
        mockMvc.perform(get("/api/store/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.slug == 'travel-cup-500')].minPriceCents")
                        .value(org.hamcrest.Matchers.contains(5900)))
                .andExpect(jsonPath("$[?(@.slug == 'travel-cup-500')].skuCount")
                        .value(org.hamcrest.Matchers.contains(1)));

        mockMvc.perform(put("/api/admin/products/" + productId).session(admin.session())
                        .cookie(admin.csrf()).header("X-XSRF-TOKEN", admin.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(disableBlack.formatted(digitalCategoryId, blackSkuId, whiteSkuId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_PUBLISHABLE"));

        mockMvc.perform(get("/api/admin/products/" + productId).session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus[?(@.skuCode == 'CUP-500-BLACK')].enabled")
                        .value(org.hamcrest.Matchers.contains(true)));
    }

    @Test
    void categoriesCanBeCreatedAndRequestIdIsEchoed() throws Exception {
        AdminSession admin = login();
        mockMvc.perform(adminPost("/api/admin/categories", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"图书\", \"slug\": \"books\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.slug").value("books"))
                .andExpect(jsonPath("$.name").value("图书"));

        mockMvc.perform(adminPost("/api/admin/categories", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"重复分类\", \"slug\": \"books\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CATEGORY_SLUG_EXISTS"));

        MvcResult storeResult = mockMvc.perform(get("/api/store/categories"))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(storeResult.getResponse().getContentAsString()).contains("\"slug\":\"books\"");

        mockMvc.perform(get("/api/store/products").header("X-Request-Id", "it-request-001"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", "it-request-001"));

        mockMvc.perform(get("/api/store/products").header("X-Request-Id", "bad id with spaces"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.matchesPattern("[a-f0-9]{32}")));

        mockMvc.perform(get("/api/store/products/not-exists").header("X-Request-Id", "it-request-404"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("X-Request-Id", "it-request-404"))
                .andExpect(jsonPath("$.requestId").value("it-request-404"));
    }

    private AdminSession login() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/admin/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        Cookie csrf = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrf).isNotNull();

        MvcResult loginResult = mockMvc.perform(post("/api/admin/auth/login")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody(ADMIN_PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return new AdminSession(csrf, session);
    }

    private long createProduct(AdminSession admin, String slug, String name, String skuCode, String specLabel,
                               long priceCents) throws Exception {
        return createProduct(admin, slug, name, skuCode, specLabel, priceCents, true);
    }

    private long createProduct(AdminSession admin, String slug, String name, String skuCode, String specLabel,
                               long priceCents, boolean enabled) throws Exception {
        MvcResult result = mockMvc.perform(adminPost("/api/admin/products", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(productBody(slug, name, skuCode, specLabel, priceCents, enabled)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String productBody(String slug, String name, String skuCode, String specLabel, long priceCents,
                               boolean enabled) {
        return """
                {"categoryId": %d, "name": "%s", "slug": "%s", "description": "首款演示商品",
                 "imageUrl": "/images/products/demo.webp",
                 "skus": [{"skuCode": "%s", "specLabel": "%s", "priceCents": %d, "enabled": %s}]}
                """.formatted(digitalCategoryId, name, slug, skuCode, specLabel, priceCents, enabled);
    }

    private String loginBody(String password) {
        return "{\"username\": \"admin\", \"password\": \"" + password + "\"}";
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor csrfPost() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/admin/auth/csrf")).andReturn();
        Cookie csrf = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        return request -> {
            request.setCookies(csrf);
            request.addHeader("X-XSRF-TOKEN", csrf.getValue());
            return request;
        };
    }

    private MockHttpServletRequestBuilder adminPost(String url, AdminSession admin) {
        return post(url)
                .session(admin.session())
                .cookie(admin.csrf())
                .header("X-XSRF-TOKEN", admin.csrf().getValue());
    }

    private record AdminSession(Cookie csrf, MockHttpSession session) {
    }
}
