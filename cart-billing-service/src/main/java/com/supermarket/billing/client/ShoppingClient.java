package com.supermarket.billing.client;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ShoppingClient {

    private final RestClient products;
    private final RestClient stocks;
    private final String inventoryToken;

    private static final String INVENTORY_TOKEN_HEADER = "X-Inventory-Operation-Token";

    public ShoppingClient(RestClient.Builder builder,
                          @Value("${supermarket.services.product-url}") String productUrl,
                          @Value("${supermarket.services.inventory-url}") String inventoryUrl,
                          @Value("${supermarket.inventory-operation-token:}") String inventoryToken) {
        this.inventoryToken = inventoryToken;
        products = client(builder, productUrl, "Product");
        stocks = client(builder, inventoryUrl, "Inventory");
    }

    public ProductSnapshot getProduct(Long productId) {
        return get(products, "/api/v1/products/{id}", productId, ProductSnapshot.class, "Product");
    }

    public StockAvailability getStock(Long productId) {
        return get(stocks, "/api/v1/stocks/{id}", productId, StockAvailability.class, "Inventory");
    }

    public DeductionOutcome deductStock(UUID operationId, List<StockLine> lines) {
        try {
            DeductionResult response = stocks.put().uri("/internal/v1/stock-operations/{id}", operationId)
                .contentType(MediaType.APPLICATION_JSON)
                .headers(headers -> {
                    if (!inventoryToken.isBlank()) headers.set(INVENTORY_TOKEN_HEADER, inventoryToken);
                })
                .body(lines).retrieve().body(DeductionResult.class);
            if (response != null && response.outcome() != null) {
                return response.outcome();
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inventory returned no deduction outcome");
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inventory outcome is unknown; retry with the same key", ex);
        }
    }

    private RestClient client(RestClient.Builder builder, String baseUrl, String service) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(3000);
        return builder.clone().baseUrl(baseUrl).requestFactory(factory)
            .defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
                if (response.getStatusCode().value() == 404) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, service + " record not found");
                }
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, service + " service is unavailable");
            })
            .build();
    }

    private <T> T get(RestClient client, String path, Long id, Class<T> type, String service) {
        try {
            T response = client.get().uri(path, id).retrieve().body(type);
            if (response == null) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, service + " returned no response body");
            }
            return response;
        } catch (RestClientException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, service + " service is unavailable", ex);
        }
    }

    public record ProductSnapshot(Long id, String sku, String name, BigDecimal unitPrice, String currency, Boolean isActive) {}

    public record StockAvailability(Long productId, Integer availableQuantity) {}

    public record StockLine(Long productId, Integer quantity) {}

    public enum DeductionOutcome { DEDUCTED, REJECTED }

    public record DeductionResult(DeductionOutcome outcome) {}
}
