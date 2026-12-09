package com.supermarket.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supermarket.product.repository.ProductRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_POSTGRES_TESTS", matches = "true")
class ProductApiTests {

    private static final String PRODUCTS = "/api/v1/products";

    @Autowired WebApplicationContext context;
    @Autowired ProductRepository products;
    @Autowired ObjectMapper json;

    private final List<Long> created = new ArrayList<>();
    private final String sku = UUID.randomUUID().toString();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    void cleanUp() {
        products.deleteAllById(created);
    }

    @Test
    void findsProductsByIdNameOrSkuAndFiltersByCategory() throws Exception {
        long audio = create(sku, "Studio " + sku, "Audio");
        create(sku + "-2", "Studio " + sku, "Power");

        mvc.perform(get(PRODUCTS + "/{id}", audio))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.currency").value("INR"));
        mvc.perform(get(PRODUCTS).param("search", "studio " + sku).param("category", "audio").param("size", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(1))
            .andExpect(jsonPath("$.content[0].id").value(audio));
        mvc.perform(get(PRODUCTS).param("search", sku).param("size", "1").param("page", "1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalElements").value(2))
            .andExpect(jsonPath("$.content[0].sku").value((sku + "-2").toUpperCase(java.util.Locale.ROOT)));
    }

    @Test
    void validatesPricesPaginationAndNormalizedSkuConflicts() throws Exception {
        long first = create(sku, "Headphones", "Audio");
        long second = create(sku + "-2", "Adapter", "Power");

        mvc.perform(post(PRODUCTS).contentType(APPLICATION_JSON).content(body(" " + sku + " ", "Extra", "Audio", "10.00")))
            .andExpect(status().isConflict());
        mvc.perform(put(PRODUCTS + "/{id}", second).contentType(APPLICATION_JSON).content(body(sku, "Adapter", "Power", "10.00")))
            .andExpect(status().isConflict());
        mvc.perform(put(PRODUCTS + "/{id}", first).contentType(APPLICATION_JSON).content(body(sku, "Headphones", "Audio", "10.001")))
            .andExpect(status().isBadRequest());
        mvc.perform(get(PRODUCTS).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(delete(PRODUCTS + "/{id}", first)).andExpect(status().isNoContent());
        mvc.perform(get(PRODUCTS + "/{id}", first)).andExpect(status().isNotFound());
    }

    private long create(String code, String name, String category) throws Exception {
        String result = mvc.perform(post(PRODUCTS).contentType(APPLICATION_JSON).content(body(code, name, category, "10.00")))
            .andExpect(status().isCreated())
            .andReturn().getResponse().getContentAsString();
        long id = json.readTree(result).get("id").asLong();
        created.add(id);
        return id;
    }

    private String body(String code, String name, String category, String price) {
        return """
            {"sku":"%s","name":"%s","category":"%s","unitPrice":%s}
            """.formatted(code, name, category, price);
    }
}
