package com.supermarket.billing.service;

import com.supermarket.billing.entity.Order.Status;
import com.supermarket.billing.repository.CartItemRepository;
import com.supermarket.billing.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@RequiredArgsConstructor
public class CartCheckoutGuard {

    private final CartItemRepository carts;
    private final OrderRepository orders;

    void lock(String customerId) {
        carts.ensureCheckoutLock(customerId);
        carts.lockCustomer(customerId);
    }

    void lockEditableCart(String customerId) {
        lock(customerId);
        requireNoPendingCheckout(customerId);
    }

    void requireNoPendingCheckout(String customerId) {
        if (orders.existsByCustomerIdAndStatus(customerId, Status.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Checkout is pending; retry with its original key");
        }
    }
}
