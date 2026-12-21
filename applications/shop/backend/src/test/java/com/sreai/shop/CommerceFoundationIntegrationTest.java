package com.sreai.shop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sreai.shop.catalog.domain.ProductSku;
import com.sreai.shop.catalog.repository.ProductSkuRepository;
import com.sreai.shop.inventory.repository.InventoryMovementRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-commerce-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CommerceFoundationIntegrationTest {

    private static final String ADMIN_PASSWORD = "test-admin-password";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ProductSkuRepository productSkuRepository;

    @Autowired
    private InventoryMovementRepository inventoryMovementRepository;

    @Test
    void buyersManageOwnAddressesAndCartsWithoutCrossAccountAccess() throws Exception {
        mockMvc.perform(get("/api/customer/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));

        BuyerSession buyerA = register("buyer-a", "buyer-a-password");
        BuyerSession buyerB = register("buyer-b", "buyer-b-password");
        assertThat(buyerA.session().getId()).isNotEqualTo(buyerB.session().getId());

        MvcResult createdAddress = mockMvc.perform(customerPost("/api/customer/addresses", buyerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("买家甲", "13800000001", "上海市", "上海市", "浦东新区", "世纪大道 100 号", null)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipientName").value("买家甲"))
                .andExpect(jsonPath("$.version").value(0))
                .andReturn();
        JsonNode address = json(createdAddress);
        long addressId = address.get("id").asLong();

        mockMvc.perform(customerGet("/api/customer/addresses", buyerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(customerGet("/api/customer/addresses/" + addressId, buyerB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ADDRESS_NOT_FOUND"));
        mockMvc.perform(customerPut("/api/customer/addresses/" + addressId, buyerB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("越权", "13800000002", "北京市", "北京市", "海淀区", "测试路 1 号", 0L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ADDRESS_NOT_FOUND"));
        mockMvc.perform(customerDelete("/api/customer/addresses/" + addressId, buyerB))
                .andExpect(status().isNotFound());

        mockMvc.perform(customerPut("/api/customer/addresses/" + addressId, buyerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("买家甲", "13800000001", "上海市", "上海市", "浦东新区", "世纪大道 100 号", 99L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADDRESS_VERSION_CONFLICT"));
        mockMvc.perform(customerPut("/api/customer/addresses/" + addressId, buyerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressBody("买家甲（更新）", "13800000001", "上海市", "上海市", "浦东新区", "世纪大道 200 号", 0L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipientName").value("买家甲（更新）"))
                .andExpect(jsonPath("$.version").value(1));

        long skuId = firstStoreSkuId();
        mockMvc.perform(customerPost("/api/customer/cart/items", buyerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cartBody(skuId, 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].skuId").value(skuId))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.totalQuantity").value(2));
        mockMvc.perform(customerGet("/api/customer/cart", buyerB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.totalQuantity").value(0));
        mockMvc.perform(customerPut("/api/customer/cart/items/" + skuId, buyerB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\": 1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("CART_ITEM_NOT_FOUND"));
        mockMvc.perform(customerDelete("/api/customer/cart/items/" + skuId, buyerB))
                .andExpect(status().isNotFound());

        mockMvc.perform(customerPut("/api/customer/cart/items/" + skuId, buyerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\": 3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(3));
        mockMvc.perform(customerPost("/api/customer/cart/items", buyerA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cartBody(skuId, 2)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].quantity").value(5));
        mockMvc.perform(customerDelete("/api/customer/cart/items/" + skuId, buyerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void entrySpecificAuthenticationSupportsSameUsernameAndExplicitSessionSwitch() throws Exception {
        BuyerSession customer = register("admin", "buyer-admin-password");
        assertThat(customer.response().get("domain").asText()).isEqualTo("CUSTOMER");
        mockMvc.perform(customerGet("/api/customer/auth/me", customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("admin"))
                .andExpect(jsonPath("$.domain").value("CUSTOMER"));
        mockMvc.perform(customerGet("/api/admin/products", customer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        AdminSession admin = loginAdmin(customer, "admin", ADMIN_PASSWORD);
        assertThat(admin.response().get("domain").asText()).isEqualTo("ADMIN");
        mockMvc.perform(customerGet("/api/admin/products", admin))
                .andExpect(status().isOk());
        mockMvc.perform(customerGet("/api/customer/cart", admin))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        BuyerSession switchedBack = loginCustomer(admin, "ADMIN", "buyer-admin-password");
        assertThat(switchedBack.response().get("domain").asText()).isEqualTo("CUSTOMER");
        mockMvc.perform(customerGet("/api/customer/cart", switchedBack))
                .andExpect(status().isOk());
        mockMvc.perform(customerGet("/api/admin/products", switchedBack))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/customer/auth/login")
                        .cookie(switchedBack.csrf())
                        .header("X-XSRF-TOKEN", switchedBack.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"" + ADMIN_PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void inventoryAdjustmentIsIdempotentAndDisabledSkuKeepsItsIdentity() throws Exception {
        AdminSession admin = loginAdmin("admin", ADMIN_PASSWORD);
        MvcResult created = mockMvc.perform(customerPost("/api/admin/products", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": 1, "name": "库存与历史测试商品", "slug": "inventory-history-product",
                                 "description": "验证 SKU 停用保留历史", "imageUrl": null,
                                 "skus": [
                                   {"skuCode": "HISTORY-BLACK", "specLabel": "曜石黑", "priceCents": 8800, "enabled": true},
                                   {"skuCode": "HISTORY-WHITE", "specLabel": "云朵白", "priceCents": 9200, "enabled": true}
                                 ]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.skus.length()").value(2))
                .andReturn();
        JsonNode product = json(created);
        long productId = product.get("id").asLong();
        long blackSkuId = skuId(product, "HISTORY-BLACK");
        long whiteSkuId = skuId(product, "HISTORY-WHITE");

        mockMvc.perform(customerPost("/api/admin/products/" + productId + "/publish", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));
        mockMvc.perform(customerGet("/api/admin/inventory", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.skuId == " + blackSkuId + ")].available")
                        .value(org.hamcrest.Matchers.contains(0)))
                .andExpect(jsonPath("$[?(@.skuId == " + whiteSkuId + ")].available")
                        .value(org.hamcrest.Matchers.contains(0)));

        mockMvc.perform(customerPost("/api/admin/inventory/" + blackSkuId + "/adjustments", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustmentBody("stock-test-add-001", 10, "首次入库")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableBefore").value(0))
                .andExpect(jsonPath("$.availableAfter").value(10));
        mockMvc.perform(customerPost("/api/admin/inventory/" + blackSkuId + "/adjustments", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustmentBody("stock-test-add-001", 10, "首次入库")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableBefore").value(0))
                .andExpect(jsonPath("$.availableAfter").value(10));
        assertThat(inventoryMovementRepository.findByRequestNo("stock-test-add-001")).isPresent();

        mockMvc.perform(customerPost("/api/admin/inventory/" + blackSkuId + "/adjustments", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustmentBody("stock-test-sub-001", -3, "盘点纠错")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableAfter").value(7));
        mockMvc.perform(customerPost("/api/admin/inventory/" + blackSkuId + "/adjustments", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustmentBody("stock-test-sub-too-many", -8, "超过库存")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("INSUFFICIENT_STOCK"));
        mockMvc.perform(customerPost("/api/admin/inventory/" + blackSkuId + "/adjustments", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustmentBody("stock-test-add-001", -1, "首次入库")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ADJUSTMENT_REQUEST_CONFLICT"));
        mockMvc.perform(customerGet("/api/admin/inventory", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.skuId == " + blackSkuId + ")].available")
                        .value(org.hamcrest.Matchers.contains(7)));

        BuyerSession buyer = register("sku-history-buyer", "sku-history-password");
        mockMvc.perform(customerPost("/api/customer/cart/items", buyer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cartBody(whiteSkuId, 1)))
                .andExpect(status().isOk());

        mockMvc.perform(customerPut("/api/admin/products/" + productId, admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"categoryId": 1, "name": "库存与历史测试商品", "slug": "inventory-history-product",
                                 "description": "验证 SKU 停用保留历史", "imageUrl": null,
                                 "skus": [
                                   {"id": %d, "skuCode": "HISTORY-BLACK", "specLabel": "曜石黑", "priceCents": 8800, "enabled": true}
                                 ]}
                                """.formatted(blackSkuId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.skus.length()").value(2))
                .andExpect(jsonPath("$.skus[?(@.skuCode == 'HISTORY-WHITE')].id")
                        .value(org.hamcrest.Matchers.contains((int) whiteSkuId)))
                .andExpect(jsonPath("$.skus[?(@.skuCode == 'HISTORY-WHITE')].enabled")
                        .value(org.hamcrest.Matchers.contains(false)));

        ProductSku retained = productSkuRepository.findById(whiteSkuId).orElseThrow();
        assertThat(retained.getId()).isEqualTo(whiteSkuId);
        assertThat(retained.isEnabled()).isFalse();
        mockMvc.perform(get("/api/store/products/inventory-history-product"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skus.length()").value(1))
                .andExpect(jsonPath("$.skus[0].id").value(blackSkuId));
        mockMvc.perform(customerGet("/api/customer/cart", buyer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].skuId").value(whiteSkuId))
                .andExpect(jsonPath("$.items[0].purchasable").value(false));
        mockMvc.perform(customerGet("/api/admin/inventory", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.skuId == " + whiteSkuId + ")].skuEnabled")
                        .value(org.hamcrest.Matchers.contains(false)));
    }

    private BuyerSession register(String username, String password) throws Exception {
        Cookie csrf = csrf("/api/customer/auth/csrf");
        MvcResult result = mockMvc.perform(post("/api/customer/auth/register")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value("CUSTOMER"))
                .andExpect(jsonPath("$.authenticated").value(true))
                .andReturn();
        return new BuyerSession(csrf, session(result), json(result));
    }

    private AdminSession loginAdmin(String username, String password) throws Exception {
        Cookie csrf = csrf("/api/admin/auth/csrf");
        MvcResult result = mockMvc.perform(post("/api/admin/auth/login")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value("ADMIN"))
                .andReturn();
        return new AdminSession(csrf, session(result), json(result));
    }

    private AdminSession loginAdmin(BuyerSession current, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/auth/login")
                        .session(current.session())
                        .cookie(current.csrf())
                        .header("X-XSRF-TOKEN", current.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value("ADMIN"))
                .andReturn();
        return new AdminSession(current.csrf(), session(result), json(result));
    }

    private BuyerSession loginCustomer(AdminSession current, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/customer/auth/login")
                        .session(current.session())
                        .cookie(current.csrf())
                        .header("X-XSRF-TOKEN", current.csrf().getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.domain").value("CUSTOMER"))
                .andReturn();
        return new BuyerSession(current.csrf(), session(result), json(result));
    }

    private Cookie csrf(String endpoint) throws Exception {
        MvcResult result = mockMvc.perform(get(endpoint))
                .andExpect(status().isOk())
                .andReturn();
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        return cookie;
    }

    private MockHttpSession session(MvcResult result) {
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return session;
    }

    private JsonNode json(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private long firstStoreSkuId() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/store/products/nebula-studio-headphones"))
                .andExpect(status().isOk())
                .andReturn();
        return json(result).get("skus").get(0).get("id").asLong();
    }

    private long skuId(JsonNode product, String skuCode) {
        for (JsonNode sku : product.get("skus")) {
            if (skuCode.equals(sku.get("skuCode").asText())) {
                return sku.get("id").asLong();
            }
        }
        throw new AssertionError("SKU not found: " + skuCode);
    }

    private String addressBody(String recipient, String phone, String province, String city,
                               String district, String detail, Long version) {
        return """
                {"recipientName":"%s","phone":"%s","province":"%s","city":"%s","district":"%s",
                 "detailAddress":"%s"%s}
                """.formatted(
                recipient,
                phone,
                province,
                city,
                district,
                detail,
                version == null ? "" : ",\"version\":" + version);
    }

    private String cartBody(long skuId, int quantity) {
        return "{\"skuId\":" + skuId + ",\"quantity\":" + quantity + "}";
    }

    private String adjustmentBody(String requestNo, int delta, String reason) {
        return "{\"requestNo\":\"" + requestNo + "\",\"quantityDelta\":" + delta + ",\"reason\":\"" + reason + "\"}";
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerGet(
            String url, BuyerSession session) {
        return get(url).session(session.session()).cookie(session.csrf());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerGet(
            String url, AdminSession session) {
        return get(url).session(session.session()).cookie(session.csrf());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerPost(
            String url, BuyerSession session) {
        return post(url)
                .session(session.session())
                .cookie(session.csrf())
                .header("X-XSRF-TOKEN", session.csrf().getValue());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerPost(
            String url, AdminSession session) {
        return post(url)
                .session(session.session())
                .cookie(session.csrf())
                .header("X-XSRF-TOKEN", session.csrf().getValue());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerPut(
            String url, BuyerSession session) {
        return put(url)
                .session(session.session())
                .cookie(session.csrf())
                .header("X-XSRF-TOKEN", session.csrf().getValue());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerPut(
            String url, AdminSession session) {
        return put(url)
                .session(session.session())
                .cookie(session.csrf())
                .header("X-XSRF-TOKEN", session.csrf().getValue());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder customerDelete(
            String url, BuyerSession session) {
        return delete(url)
                .session(session.session())
                .cookie(session.csrf())
                .header("X-XSRF-TOKEN", session.csrf().getValue());
    }

    private record BuyerSession(Cookie csrf, MockHttpSession session, JsonNode response) {
    }

    private record AdminSession(Cookie csrf, MockHttpSession session, JsonNode response) {
    }
}
