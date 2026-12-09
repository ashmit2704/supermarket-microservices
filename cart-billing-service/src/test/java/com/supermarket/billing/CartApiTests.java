package com.supermarket.billing;

import com.supermarket.billing.client.ShoppingClient;
import com.supermarket.billing.client.ShoppingClient.StockAvailability;
import com.supermarket.billing.client.ShoppingClient.StockLine;
import com.supermarket.billing.client.ShoppingClient.DeductionOutcome;
import com.supermarket.billing.repository.OrderRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.supermarket.billing.repository.CartItemRepository;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static com.supermarket.billing.CartServiceTests.PRODUCT;
import static com.supermarket.billing.CartServiceTests.PRODUCT_ID;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_POSTGRES_TESTS", matches = "true")
class CartApiTests {

    @Autowired WebApplicationContext context;
    @Autowired CartItemRepository items;
    @Autowired OrderRepository orders;
    @MockBean ShoppingClient shopping;

    private final String customer = UUID.randomUUID().toString();
    private final String otherCustomer = UUID.randomUUID().toString();
    private final UUID checkoutKey = UUID.randomUUID();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        when(shopping.getProduct(PRODUCT_ID)).thenReturn(PRODUCT);
        when(shopping.getStock(PRODUCT_ID)).thenReturn(new StockAvailability(PRODUCT_ID, 3));
    }

    @AfterEach
    void cleanUp() {
        orders.findByIdempotencyKey(checkoutKey.toString()).ifPresent(orders::delete);
        items.deleteAll(items.findAllByCustomerIdOrderByProductId(customer));
        items.deleteAll(items.findAllByCustomerIdOrderByProductId(otherCustomer));
    }

    @Test
    void persistsAddsUpdatesAndRemovalWithinOneCart() throws Exception {
        mvc.perform(get("/api/v1/carts/{customerId}", customer))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        add(customer, 2);
        add(customer, 1);
        mvc.perform(get("/api/v1/carts/{customerId}", customer))
            .andExpect(jsonPath("$.items[0].productId").value(PRODUCT_ID))
            .andExpect(jsonPath("$.items[0].quantity").value(3));
        mvc.perform(post("/api/v1/carts/{customerId}/items", customer)
                .contentType(APPLICATION_JSON).content(addBody(1)))
            .andExpect(status().isConflict());
        mvc.perform(put("/api/v1/carts/{customerId}/items/{id}", customer, PRODUCT_ID)
                .contentType(APPLICATION_JSON).content("{\"quantity\":1}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(1));
        mvc.perform(delete("/api/v1/carts/{customerId}/items/{id}", customer, PRODUCT_ID))
            .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/carts/{customerId}", customer)).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void clearsOnlyTheRequestedCartAndRejectsInvalidInputs() throws Exception {
        add(customer, 1);
        add(otherCustomer, 2);
        mvc.perform(delete("/api/v1/carts/{customerId}/items", customer))
            .andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/carts/{customerId}", customer)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/carts/{customerId}", otherCustomer))
            .andExpect(jsonPath("$.items[0].quantity").value(2));
        mvc.perform(post("/api/v1/carts/{customerId}/items", customer)
                .contentType(APPLICATION_JSON).content(addBody(0)))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/carts/{customerId}", "a".repeat(65)))
            .andExpect(status().isBadRequest());
    }

    @Test
    void resumesAnInterruptedCheckoutAndReturnsTheOriginalReceipt() throws Exception {
        add(customer, 2);
        var lines = List.of(new StockLine(PRODUCT_ID, 2));
        when(shopping.deductStock(checkoutKey, lines))
            .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inventory response lost"))
            .thenReturn(DeductionOutcome.DEDUCTED);

        mvc.perform(post("/api/v1/carts/{customerId}/checkout", customer))
            .andExpect(status().isBadRequest());
        mvc.perform(checkout(customer, checkoutKey)).andExpect(status().isServiceUnavailable());
        mvc.perform(checkout(customer, UUID.randomUUID())).andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/carts/{customerId}/items", customer)).andExpect(status().isConflict());
        mvc.perform(checkout(otherCustomer, checkoutKey)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/carts/{customerId}", customer))
            .andExpect(jsonPath("$.items[0].quantity").value(2));

        doThrow(new AssertionError("Retry must use the saved price")).when(shopping).getProduct(PRODUCT_ID);
        var original = mvc.perform(checkout(customer, checkoutKey))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalInr").value(2998.00))
            .andExpect(jsonPath("$.lines[0].name").value(PRODUCT.name()))
            .andReturn().getResponse().getContentAsString();
        var replay = mvc.perform(checkout(customer, checkoutKey)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();

        assertEquals(original, replay);
        mvc.perform(get("/api/v1/carts/{customerId}", customer)).andExpect(jsonPath("$.items").isEmpty());
        verify(shopping, times(2)).deductStock(checkoutKey, lines);
    }

    @Test
    void keepsTheCartAfterARejectedDeductionAndReleasesItForEdits() throws Exception {
        add(customer, 2);
        var lines = List.of(new StockLine(PRODUCT_ID, 2));
        when(shopping.deductStock(checkoutKey, lines)).thenReturn(DeductionOutcome.REJECTED);

        mvc.perform(checkout(customer, checkoutKey)).andExpect(status().isConflict());
        mvc.perform(checkout(customer, checkoutKey)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/carts/{customerId}", customer))
            .andExpect(jsonPath("$.items[0].quantity").value(2));
        mvc.perform(delete("/api/v1/carts/{customerId}/items", customer)).andExpect(status().isNoContent());
        verify(shopping).deductStock(checkoutKey, lines);
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder checkout(String customerId, UUID key) {
        return post("/api/v1/carts/{customerId}/checkout", customerId).header("Idempotency-Key", key.toString());
    }

    private void add(String customerId, int quantity) throws Exception {
        mvc.perform(post("/api/v1/carts/{customerId}/items", customerId)
                .contentType(APPLICATION_JSON).content(addBody(quantity)))
            .andExpect(status().isOk());
    }

    private String addBody(int quantity) {
        return "{\"productId\":%d,\"quantity\":%d}".formatted(PRODUCT_ID, quantity);
    }
}
