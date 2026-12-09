package com.supermarket.inventory.controller;

import com.supermarket.inventory.dto.StockDtos.*;
import com.supermarket.inventory.service.StockService;
import com.supermarket.inventory.security.StockOperationAccess;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@RestController
@RequestMapping("/api/v1/stocks")
@RequiredArgsConstructor
public class StockController {

    private final StockService stockService;
    private final ObjectProvider<StockOperationAccess> access;

    @GetMapping
    public Page<StockResponseDto> list(@RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page must be nonnegative and size must be between 1 and 100");
        }
        return stockService.findAll(PageRequest.of(page, size, Sort.by("productId")));
    }

    @GetMapping("/{productId}")
    public StockResponseDto get(@PathVariable Long productId) {
        return stockService.findByProductId(productId);
    }

    @PostMapping
    public ResponseEntity<StockResponseDto> create(@Valid @RequestBody StockUpsertDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(stockService.create(request));
    }

    @PutMapping
    public StockResponseDto upsert(@Valid @RequestBody StockUpsertDto request) {
        return stockService.upsert(request);
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<Void> delete(@PathVariable Long productId) {
        stockService.delete(productId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/deduct")
    public ResponseEntity<Void> deduct(@NotEmpty @RequestBody List<@NotNull @Valid StockDeductItem> items) {
        if (access.getIfAvailable() != null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Stock operation not found");
        }
        stockService.deductBatch(items);
        return ResponseEntity.noContent().build();
    }
}
