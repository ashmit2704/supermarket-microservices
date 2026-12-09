package com.supermarket.product.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public final class ProductDtos {

    public record ProductUpsertDto(
        @NotBlank @Size(max = 64) String sku,
        @NotBlank @Size(max = 160) String name,
        @NotBlank @Size(max = 64) String category,
        @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal unitPrice
    ) {}

    public record ProductResponseDto(
        Long id,
        String sku,
        String name,
        String category,
        BigDecimal unitPrice,
        String currency,
        Boolean isActive
    ) {}
}