package com.sreai.shop;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:shop-seed-test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;"
                + "CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SeedCatalogIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void demoCatalogIsPublishedWithImagesDescriptionsAndSpecs() throws Exception {
        mockMvc.perform(get("/api/store/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].slug").value("digital"))
                .andExpect(jsonPath("$[7].slug").value("books"));

        MvcResult result = mockMvc.perform(get("/api/store/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(27))
                .andExpect(jsonPath("$[0].slug").value("nebula-studio-headphones"))
                .andExpect(jsonPath("$[0].imageUrl")
                        .value("/images/products/nebula-studio-headphones.webp"))
                .andExpect(jsonPath("$[0].description").isNotEmpty())
                .andExpect(jsonPath("$[0].minPriceCents").value(109900))
                .andExpect(jsonPath("$[0].maxPriceCents").value(119900))
                .andExpect(jsonPath("$[0].skuCount").value(3))
                .andReturn();

        JsonNode products = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(products).allSatisfy(product -> {
            assertThat(product.path("imageUrl").asText()).startsWith("/images/products/");
            assertThat(product.path("imageUrl").asText()).endsWith(".webp");
            assertThat(product.path("description").asText()).isNotBlank();
            assertThat(product.path("skuCount").asInt()).isGreaterThanOrEqualTo(2);
        });

        mockMvc.perform(get("/api/store/products").param("category", "home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        mockMvc.perform(get("/api/store/products").param("category", "food"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));

        mockMvc.perform(get("/api/store/products/nebula-studio-headphones"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrl")
                        .value("/images/products/nebula-studio-headphones.webp"))
                .andExpect(jsonPath("$.skus.length()").value(3))
                .andExpect(jsonPath("$.skus[0].specLabel").value("云雾白"))
                .andExpect(jsonPath("$.skus[0].priceCents").value(109900));
    }
}
