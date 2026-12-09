package com.supermarket.billing.entity;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "orders")
@Getter @NoArgsConstructor @AllArgsConstructor @Builder
public class Order {

    public enum Status { PENDING, COMPLETED, REJECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, unique = true, length = 32, updatable = false)
    private String orderNumber;

    @Column(name = "customer_id", nullable = false, length = 64, updatable = false)
    private String customerId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 64, updatable = false)
    private String idempotencyKey;

    @Setter
    @Column(name = "total_inr", nullable = false, precision = 10, scale = 2, updatable = false)
    private BigDecimal totalInr;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    @OneToMany(mappedBy = "order", cascade = CascadeType.PERSIST)
    @OrderBy("productId ASC")
    @Builder.Default
    private List<OrderItem> items = new ArrayList<>();
}
