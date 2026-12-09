package com.supermarket.inventory.repository;

import com.supermarket.inventory.entity.StockOperation;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockOperationRepository extends JpaRepository<StockOperation, UUID> {

    @Modifying
    @Query(value = """
        INSERT INTO stock_operations (operation_id, request_items, outcome)
        VALUES (:id, :items, 'PENDING')
        ON CONFLICT (operation_id) DO NOTHING
        """, nativeQuery = true)
    int claim(@Param("id") UUID id, @Param("items") String items);
}
