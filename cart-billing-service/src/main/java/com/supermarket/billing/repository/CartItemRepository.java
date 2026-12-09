package com.supermarket.billing.repository;

import com.supermarket.billing.entity.CartItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    List<CartItem> findAllByCustomerIdOrderByProductId(String customerId);

    Optional<CartItem> findByCustomerIdAndProductId(String customerId, Long productId);

    @Modifying
    @Query(value = """
        INSERT INTO cart_checkout_locks (customer_id) VALUES (:customerId)
        ON CONFLICT (customer_id) DO NOTHING
        """, nativeQuery = true)
    void ensureCheckoutLock(@Param("customerId") String customerId);

    @Query(value = """
        SELECT customer_id FROM cart_checkout_locks
        WHERE customer_id = :customerId FOR UPDATE
        """, nativeQuery = true)
    String lockCustomer(@Param("customerId") String customerId);

    @Modifying
    @Query("delete from CartItem item where item.customerId = :customerId")
    void clearByCustomerId(@Param("customerId") String customerId);
}
