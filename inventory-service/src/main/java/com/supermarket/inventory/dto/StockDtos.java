package com.supermarket.inventory.dto;

import jakarta.validation.constraints.*;

public final class StockDtos {

    public record StockDeductItem(
        @NotNull @Positive Long productId,
        @NotNull @Min(1) Integer quantity
    ) {}

    public record StockUpsertDto(
        @NotNull @Positive Long productId,
        @NotBlank @Size(max = 64) String sku,
        @NotNull @Min(0) Integer availableQuantity,
        @Min(0) Integer version
    ) {}

    public record StockResponseDto(
        Long productId,
        String sku,
        Integer availableQuantity,
        Integer version
    ) {}
}