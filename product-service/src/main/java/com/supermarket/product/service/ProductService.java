package com.supermarket.product.service;

import com.supermarket.product.dto.ProductDtos.*;
import com.supermarket.product.entity.Product;
import com.supermarket.product.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;

    @Transactional(readOnly = true)
    public Page<ProductResponseDto> findAll(String search, String category, Pageable pageable) {
        String query = search == null ? "" : search.strip();
        String categoryFilter = category == null ? "" : category.strip();
        return productRepository.search(query, categoryFilter, pageable).map(this::toDto);
    }

    @Transactional(readOnly = true)
    public ProductResponseDto findById(Long id) {
        return toDto(requireProduct(id));
    }

    @Transactional
    public ProductResponseDto create(ProductUpsertDto dto) {
        String sku = normalizeSku(dto.sku());
        if (productRepository.existsBySkuIgnoreCase(sku)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU already exists");
        }
        Product entity = Product.builder()
            .sku(sku)
            .name(dto.name().trim())
            .category(dto.category().trim())
            .unitPrice(dto.unitPrice())
            .build();
        return toDto(productRepository.save(entity));
    }

    @Transactional
    public ProductResponseDto update(Long id, ProductUpsertDto dto) {
        Product entity = requireProduct(id);
        String sku = normalizeSku(dto.sku());
        if (productRepository.existsBySkuIgnoreCaseAndIdNot(sku, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "SKU already exists");
        }
        entity.setSku(sku);
        entity.setName(dto.name().trim());
        entity.setCategory(dto.category().trim());
        entity.setUnitPrice(dto.unitPrice());
        entity.setUpdatedAt(Instant.now());
        return toDto(productRepository.save(entity));
    }

    @Transactional
    public void delete(Long id) {
        productRepository.delete(requireProduct(id));
    }

    private String normalizeSku(String value) {
        String sku = value.strip().toUpperCase(Locale.ROOT);
        if (sku.length() > 64) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Normalized SKU must be at most 64 characters");
        }
        return sku;
    }

    private Product requireProduct(Long id) {
        return productRepository.findById(id)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found"));
    }

    private ProductResponseDto toDto(Product p) {
        return new ProductResponseDto(
            p.getId(), p.getSku(), p.getName(), p.getCategory(),
            p.getUnitPrice(), p.getCurrency(), p.getIsActive()
        );
    }
}