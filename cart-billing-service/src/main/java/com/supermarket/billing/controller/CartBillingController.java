package com.supermarket.billing.controller;

import com.supermarket.billing.dto.BillingDtos.*;
import com.supermarket.billing.service.CartService;
import com.supermarket.billing.service.CheckoutService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/carts/{customerId}")
@RequiredArgsConstructor
public class CartBillingController {

    private final CartService carts;
    private final CheckoutService checkout;

    @PostMapping("/checkout")
    public OrderReceiptDto checkout(@PathVariable @NotBlank @Size(max = 64) String customerId,
                                    @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return checkout.checkout(customerId, idempotencyKey);
    }

    @GetMapping
    public CartDto get(@PathVariable @NotBlank @Size(max = 64) String customerId) {
        return carts.getCart(customerId);
    }

    @PostMapping("/items")
    public CartItemDto add(@PathVariable @NotBlank @Size(max = 64) String customerId,
                           @Valid @RequestBody CartItemRequest request) {
        return carts.add(customerId, request.productId(), request.quantity());
    }

    @PutMapping("/items/{productId}")
    public CartItemDto update(@PathVariable @NotBlank @Size(max = 64) String customerId,
                              @PathVariable @Positive Long productId,
                              @Valid @RequestBody CartQuantityRequest request) {
        return carts.update(customerId, productId, request.quantity());
    }

    @DeleteMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable @NotBlank @Size(max = 64) String customerId,
                       @PathVariable @Positive Long productId) {
        carts.remove(customerId, productId);
    }

    @DeleteMapping("/items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@PathVariable @NotBlank @Size(max = 64) String customerId) {
        carts.clear(customerId);
    }
}
