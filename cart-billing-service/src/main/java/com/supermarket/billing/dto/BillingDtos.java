package com.supermarket.billing.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class BillingDtos {

    public record CartItemRequest(
        @NotNull @Positive Long productId,
        @NotNull @Min(1) Integer quantity
    ) {}

    public record CartQuantityRequest(@NotNull @Min(1) Integer quantity) {}

    public record CartItemDto(Long productId, Integer quantity) {}

    public record CartDto(String customerId, List<CartItemDto> items) {}

    public record OrderLineDto(
        String sku,
        String name,
        Integer quantity,
        BigDecimal unitPriceInr,
        BigDecimal lineTotalInr
    ) {}

    public record OrderReceiptDto(
        String orderNumber,
        Instant createdAt,
        BigDecimal totalInr,
        List<OrderLineDto> lines
    ) {}
}