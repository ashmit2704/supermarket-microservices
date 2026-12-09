package com.supermarket.inventory.controller;

import com.supermarket.inventory.dto.StockDtos.StockDeductItem;
import com.supermarket.inventory.entity.StockOperation.Outcome;
import com.supermarket.inventory.service.StockService;
import com.supermarket.inventory.security.StockOperationAccess;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/v1/stock-operations")
@RequiredArgsConstructor
public class StockOperationController {

    private final StockService stocks;
    private final ObjectProvider<StockOperationAccess> access;

    @PutMapping("/{operationId}")
    public StockOperationResult deduct(@PathVariable UUID operationId,
            @RequestHeader(name = "X-Inventory-Operation-Token", required = false) String token,
            @NotEmpty @RequestBody List<@NotNull @Valid StockDeductItem> items) {
        access.ifAvailable(guard -> guard.requireToken(token));
        return new StockOperationResult(stocks.deductOnce(operationId, items));
    }

    public record StockOperationResult(Outcome outcome) {}
}
