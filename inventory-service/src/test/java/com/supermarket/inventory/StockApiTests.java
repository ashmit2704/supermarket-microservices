package com.supermarket.inventory;

import com.supermarket.inventory.repository.StockRepository;
import com.supermarket.inventory.repository.StockOperationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_POSTGRES_TESTS", matches = "true")
class StockApiTests {

    private static final String STOCKS = "/api/v1/stocks";

    @Autowired WebApplicationContext context;
    @Autowired StockRepository stocks;
    @Autowired StockOperationRepository operations;
    private final UUID operationId = UUID.randomUUID();
    private final List<Long> created = new ArrayList<>();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    void cleanUp() {
        operations.deleteById(operationId);
        created.forEach(id -> stocks.findByProductId(id).ifPresent(stocks::delete));
    }

    @Test
    void managesStockAndRejectsAStaleAdminUpdate() throws Exception {
        long id = create(5);
        String update = """
            {"productId":%d,"sku":"%s","availableQuantity":8,"version":0}
            """.formatted(id, UUID.randomUUID());
        mvc.perform(put(STOCKS).contentType(APPLICATION_JSON).content(update))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.availableQuantity").value(8))
            .andExpect(jsonPath("$.version").value(1));
        mvc.perform(put(STOCKS).contentType(APPLICATION_JSON).content(update))
            .andExpect(status().isConflict());
        mvc.perform(delete(STOCKS + "/{id}", id)).andExpect(status().isNoContent());
        mvc.perform(get(STOCKS + "/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidBatchesAndRollsBackWhenALaterLineFails() throws Exception {
        long first = create(5);
        long second = create(1);

        mvc.perform(post(STOCKS + "/deduct").contentType(APPLICATION_JSON).content("[]"))
            .andExpect(status().isBadRequest());
        mvc.perform(post(STOCKS + "/deduct").contentType(APPLICATION_JSON).content("[null]"))
            .andExpect(status().isBadRequest());
        mvc.perform(post(STOCKS + "/deduct").contentType(APPLICATION_JSON).content(batch(first, -1)))
            .andExpect(status().isBadRequest());
        mvc.perform(post(STOCKS + "/deduct").contentType(APPLICATION_JSON).content("""
            [{"productId":%d,"quantity":2},{"productId":%d,"quantity":2}]
            """.formatted(first, second)))
            .andExpect(status().isConflict());

        mvc.perform(get(STOCKS + "/{id}", first)).andExpect(jsonPath("$.availableQuantity").value(5));
        mvc.perform(get(STOCKS + "/{id}", second)).andExpect(jsonPath("$.availableQuantity").value(1));
    }

    @Test
    void onlyOneConcurrentRequestCanDeductTheLastUnit() throws Exception {
        long id = create(1);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> deduct = () -> {
                ready.countDown();
                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent requests did not start");
                }
                return mvc.perform(post(STOCKS + "/deduct").contentType(APPLICATION_JSON).content(batch(id, 1)))
                    .andReturn().getResponse().getStatus();
            };
            var first = executor.submit(deduct);
            var second = executor.submit(deduct);
            if (!ready.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Concurrent requests are not ready");
            }
            start.countDown();
            assertEquals(List.of(204, 409), List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS))
                .stream().sorted().toList());
        }
        mvc.perform(get(STOCKS + "/{id}", id)).andExpect(jsonPath("$.availableQuantity").value(0));
    }

    @Test
    void replaysAnOperationOnceAndRejectsChangedLines() throws Exception {
        long product = create(5);
        String operation = "/internal/v1/stock-operations/" + operationId;
        mvc.perform(put(operation).contentType(APPLICATION_JSON).content(batch(product, 2)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("DEDUCTED"));
        mvc.perform(put(operation).contentType(APPLICATION_JSON).content(batch(product, 2)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("DEDUCTED"));
        mvc.perform(put(operation).contentType(APPLICATION_JSON).content(batch(product, 1)))
            .andExpect(status().isConflict());
        mvc.perform(get(STOCKS + "/{id}", product)).andExpect(jsonPath("$.availableQuantity").value(3));
    }

    @Test
    void concurrentRetriesWithOneOperationIdBothSeeOneDeduction() throws Exception {
        long product = create(5);
        String operation = "/internal/v1/stock-operations/" + operationId;
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<String> deduct = () -> {
                if (!start.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent retry did not start");
                }
                return mvc.perform(put(operation).contentType(APPLICATION_JSON).content(batch(product, 2)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.outcome").value("DEDUCTED"))
                    .andReturn().getResponse().getContentAsString();
            };
            var first = executor.submit(deduct);
            var second = executor.submit(deduct);
            start.countDown();
            assertEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
        mvc.perform(get(STOCKS + "/{id}", product)).andExpect(jsonPath("$.availableQuantity").value(3));
    }

    @Test
    void recordsRejectionWithoutChangingAnyStock() throws Exception {
        long available = create(5);
        long limited = create(1);
        String operation = "/internal/v1/stock-operations/" + operationId;
        String lines = """
            [{"productId":%d,"quantity":2},{"productId":%d,"quantity":2}]
            """.formatted(available, limited);
        mvc.perform(put(operation).contentType(APPLICATION_JSON).content(lines))
            .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("REJECTED"));
        mvc.perform(put(operation).contentType(APPLICATION_JSON).content(lines))
            .andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("REJECTED"));
        mvc.perform(get(STOCKS + "/{id}", available)).andExpect(jsonPath("$.availableQuantity").value(5));
    }

    private long create(int quantity) throws Exception {
        long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        mvc.perform(post(STOCKS).contentType(APPLICATION_JSON).content("""
            {"productId":%d,"sku":"%s","availableQuantity":%d}
            """.formatted(id, UUID.randomUUID(), quantity)))
            .andExpect(status().isCreated());
        created.add(id);
        return id;
    }

    private String batch(long id, int quantity) {
        return """
            [{"productId":%d,"quantity":%d}]
            """.formatted(id, quantity);
    }
}
