package com.supermarket.inventory.entity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "stock_operations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockOperation {

    public enum Outcome { PENDING, DEDUCTED, REJECTED }

    @Id
    @Column(name = "operation_id")
    private UUID operationId;

    @Column(name = "request_items", nullable = false, columnDefinition = "text")
    private String requestItems;

    @Setter
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Outcome outcome;
}
