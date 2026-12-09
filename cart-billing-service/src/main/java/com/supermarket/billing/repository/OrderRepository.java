package com.supermarket.billing.repository;

import com.supermarket.billing.entity.Order;
import com.supermarket.billing.entity.Order.Status;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByIdempotencyKey(String idempotencyKey);

    boolean existsByCustomerIdAndStatus(String customerId, Status status);
}
