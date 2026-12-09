package com.supermarket.billing.service;

import com.supermarket.billing.client.ShoppingClient;
import com.supermarket.billing.client.ShoppingClient.DeductionOutcome;
import com.supermarket.billing.client.ShoppingClient.StockLine;
import com.supermarket.billing.dto.BillingDtos.OrderLineDto;
import com.supermarket.billing.dto.BillingDtos.OrderReceiptDto;
import com.supermarket.billing.entity.Order;
import com.supermarket.billing.entity.Order.Status;
import com.supermarket.billing.entity.OrderItem;
import com.supermarket.billing.repository.CartItemRepository;
import com.supermarket.billing.repository.OrderRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class CheckoutTransactions {

    private static final BigDecimal MAX_TOTAL = new BigDecimal("99999999.99");

    private final CartCheckoutGuard guard;
    private final CartItemRepository carts;
    private final OrderRepository orders;
    private final ShoppingClient shopping;

    @Transactional
    public CheckoutAttempt prepare(String customerId, UUID key) {
        guard.lock(customerId);
        Order existing = orders.findByIdempotencyKey(key.toString()).orElse(null);
        if (existing != null) {
            requireOwner(existing, customerId);
            return attempt(existing);
        }

        guard.requireNoPendingCheckout(customerId);
        var cart = carts.findAllByCustomerIdOrderByProductId(customerId);
        if (cart.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart is empty");
        }

        Order order = Order.builder()
            .orderNumber(UUID.randomUUID().toString().replace("-", ""))
            .customerId(customerId)
            .idempotencyKey(key.toString())
            .status(Status.PENDING)
            .createdAt(Instant.now().truncatedTo(ChronoUnit.MICROS))
            .build();
        BigDecimal total = BigDecimal.ZERO;
        for (var item : cart) {
            var product = shopping.getProduct(item.getProductId());
            if (!Boolean.TRUE.equals(product.isActive())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A product in the cart is no longer active");
            }
            BigDecimal unitPrice = validPrice(product, item.getProductId());
            total = total.add(unitPrice.multiply(BigDecimal.valueOf(item.getQuantity())));
            if (total.compareTo(MAX_TOTAL) > 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart total exceeds the supported INR amount");
            }
            order.getItems().add(OrderItem.builder()
                .order(order)
                .productId(item.getProductId())
                .sku(product.sku())
                .productName(product.name())
                .quantity(item.getQuantity())
                .unitPrice(unitPrice)
                .build());
        }
        order.setTotalInr(total);
        orders.save(order);
        return attempt(order);
    }

    @Transactional
    public Optional<OrderReceiptDto> finish(String customerId, UUID key, DeductionOutcome outcome) {
        guard.lock(customerId);
        Order order = orders.findByIdempotencyKey(key.toString()).orElseThrow();
        requireOwner(order, customerId);
        if (order.getStatus() == Status.PENDING) {
            switch (outcome) {
                case REJECTED -> order.setStatus(Status.REJECTED);
                case DEDUCTED -> {
                    carts.clearByCustomerId(customerId);
                    order.setStatus(Status.COMPLETED);
                }
            }
        }
        return order.getStatus() == Status.COMPLETED ? Optional.of(receipt(order)) : Optional.empty();
    }

    private CheckoutAttempt attempt(Order order) {
        return switch (order.getStatus()) {
            case COMPLETED -> new CheckoutAttempt(receipt(order), List.of());
            case PENDING -> new CheckoutAttempt(null, order.getItems().stream()
                .map(item -> new StockLine(item.getProductId(), item.getQuantity())).toList());
            case REJECTED -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock deduction was rejected");
        };
    }

    private BigDecimal validPrice(ShoppingClient.ProductSnapshot product, Long productId) {
        BigDecimal price = product.unitPrice();
        if (!productId.equals(product.id()) || !"INR".equals(product.currency())
                || product.name() == null || product.name().isBlank() || product.name().length() > 160
                || product.sku() == null || product.sku().isBlank() || product.sku().length() > 64
                || price == null || price.signum() <= 0 || price.compareTo(MAX_TOTAL) > 0
                || price.stripTrailingZeros().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Catalog returned invalid pricing data");
        }
        return price.setScale(2, RoundingMode.UNNECESSARY);
    }

    private void requireOwner(Order order, String customerId) {
        if (!order.getCustomerId().equals(customerId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency key is already in use");
        }
    }

    private OrderReceiptDto receipt(Order order) {
        var lines = order.getItems().stream().map(item -> new OrderLineDto(item.getSku(), item.getProductName(),
            item.getQuantity(), item.getUnitPrice(), item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()))))
            .toList();
        return new OrderReceiptDto(order.getOrderNumber(), order.getCreatedAt(), order.getTotalInr(), lines);
    }

    public record CheckoutAttempt(OrderReceiptDto receipt, List<StockLine> lines) {}
}
