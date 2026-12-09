package com.supermarket.product.repository;

import com.supermarket.product.entity.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {
    boolean existsBySkuIgnoreCase(String sku);
    boolean existsBySkuIgnoreCaseAndIdNot(String sku, Long id);

    @Query("""
        select p from Product p
        where (locate(lower(:search), lower(p.name)) > 0 or locate(lower(:search), lower(p.sku)) > 0)
          and (:category = '' or lower(p.category) = lower(:category))
        """)
    Page<Product> search(@Param("search") String search, @Param("category") String category, Pageable pageable);
}
