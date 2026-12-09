package com.supermarket.inventory.service;

import com.supermarket.inventory.dto.StockDtos.*;
import com.supermarket.inventory.entity.Stock;
import com.supermarket.inventory.entity.StockOperation.Outcome;
import com.supermarket.inventory.repository.StockOperationRepository;
import com.supermarket.inventory.repository.StockRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class StockService {

    private final StockRepository stockRepository;
    private final StockOperationRepository operations;

    @Transactional(readOnly = true)
    public Page<StockResponseDto> findAll(Pageable pageable) {
        return stockRepository.findAll(pageable).map(this::toDto);
    }

    @Transactional(readOnly = true)
    public StockResponseDto findByProductId(Long productId) {
        return toDto(requireStock(productId));
    }

    @Transactional
    public StockResponseDto create(StockUpsertDto request) {
        return toDto(stockRepository.saveAndFlush(newStock(request)));
    }

    @Transactional
    public StockResponseDto upsert(StockUpsertDto request) {
        Stock stock = stockRepository.findByProductId(request.productId())
            .orElseGet(() -> newStock(request));
        if (request.version() != null && !request.version().equals(stock.getVersion())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock changed since it was read");
        }
        stock.setSku(normalizeSku(request.sku()));
        stock.setAvailableQuantity(request.availableQuantity());
        stock.setUpdatedAt(Instant.now());
        return toDto(stockRepository.saveAndFlush(stock));
    }

    @Transactional
    public void delete(Long productId) {
        stockRepository.delete(requireStock(productId));
    }

    @Transactional
    public void deductBatch(List<StockDeductItem> items) {
        deduct(quantities(items));
    }

    @Transactional
    public Outcome deductOnce(UUID operationId, List<StockDeductItem> items) {
        Map<Long, Long> requested = quantities(items);
        String requestItems = requested.toString();
        boolean claimed = operations.claim(operationId, requestItems) == 1;
        var operation = operations.findById(operationId).orElseThrow();
        if (!operation.getRequestItems().equals(requestItems)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Operation ID already belongs to another stock request");
        }
        if (claimed) {
            try {
                deduct(requested);
                operation.setOutcome(Outcome.DEDUCTED);
            } catch (ResponseStatusException rejected) {
                // The preflight checks run before changing any quantity.
                operation.setOutcome(Outcome.REJECTED);
            }
        }
        return operation.getOutcome();
    }

    private Map<Long, Long> quantities(List<StockDeductItem> items) {
        Map<Long, Long> quantities = new TreeMap<>();
        for (StockDeductItem item : items) {
            quantities.merge(item.productId(), item.quantity().longValue(), Long::sum);
        }
        return quantities;
    }

    private void deduct(Map<Long, Long> requested) {
        Map<Stock, Integer> changes = new LinkedHashMap<>();
        requested.forEach((productId, quantity) -> {
            Stock stock = requireStock(productId);
            if (stock.getAvailableQuantity() < quantity) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Insufficient stock for SKU " + stock.getSku());
            }
            changes.put(stock, stock.getAvailableQuantity() - quantity.intValue());
        });
        Instant now = Instant.now();
        changes.forEach((stock, quantity) -> {
            stock.setAvailableQuantity(quantity);
            stock.setUpdatedAt(now);
        });
    }

    private Stock requireStock(Long productId) {
        return stockRepository.findByProductId(productId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Stock not found"));
    }

    private Stock newStock(StockUpsertDto request) {
        return Stock.builder()
            .productId(request.productId())
            .sku(normalizeSku(request.sku()))
            .availableQuantity(request.availableQuantity())
            .build();
    }

    private String normalizeSku(String value) {
        String sku = value.strip().toUpperCase(Locale.ROOT);
        if (sku.length() > 64) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Normalized SKU must be at most 64 characters");
        }
        return sku;
    }

    private StockResponseDto toDto(Stock stock) {
        return new StockResponseDto(stock.getProductId(), stock.getSku(), stock.getAvailableQuantity(), stock.getVersion());
    }
}
