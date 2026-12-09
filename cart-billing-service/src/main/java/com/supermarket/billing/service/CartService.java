package com.supermarket.billing.service;

import com.supermarket.billing.client.ShoppingClient;
import com.supermarket.billing.dto.BillingDtos.CartItemDto;
import com.supermarket.billing.dto.BillingDtos.CartDto;
import com.supermarket.billing.entity.CartItem;
import com.supermarket.billing.repository.CartItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartItemRepository cartItems;
    private final ShoppingClient shopping;
    private final CartCheckoutGuard checkoutGuard;

    @Transactional(readOnly = true)
    public CartDto getCart(String customerId) {
        return new CartDto(customerId, cartItems.findAllByCustomerIdOrderByProductId(customerId)
            .stream().map(this::toDto).toList());
    }

    @Transactional
    public CartItemDto add(String customerId, Long productId, int quantity) {
        checkoutGuard.lockEditableCart(customerId);
        CartItem item = cartItems.findByCustomerIdAndProductId(customerId, productId)
            .orElseGet(() -> CartItem.builder().customerId(customerId).productId(productId).quantity(0).build());
        long targetQuantity = (long) item.getQuantity() + quantity;
        checkAvailability(productId, targetQuantity);
        item.setQuantity((int) targetQuantity);
        return toDto(cartItems.save(item));
    }

    @Transactional
    public CartItemDto update(String customerId, Long productId, int quantity) {
        checkoutGuard.lockEditableCart(customerId);
        CartItem item = requireItem(customerId, productId);
        checkAvailability(productId, quantity);
        item.setQuantity(quantity);
        return toDto(item);
    }

    @Transactional
    public void remove(String customerId, Long productId) {
        checkoutGuard.lockEditableCart(customerId);
        cartItems.delete(requireItem(customerId, productId));
    }

    @Transactional
    public void clear(String customerId) {
        checkoutGuard.lockEditableCart(customerId);
        cartItems.clearByCustomerId(customerId);
    }

    private void checkAvailability(Long productId, long quantity) {
        var product = shopping.getProduct(productId);
        if (!productId.equals(product.id()) || product.isActive() == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Product returned invalid catalog data");
        }
        if (!product.isActive()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product is unavailable");
        }
        var stock = shopping.getStock(productId);
        if (!productId.equals(stock.productId()) || stock.availableQuantity() == null || stock.availableQuantity() < 0) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inventory returned invalid stock data");
        }
        if (quantity > stock.availableQuantity()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Requested quantity exceeds available stock");
        }
    }

    private CartItem requireItem(String customerId, Long productId) {
        return cartItems.findByCustomerIdAndProductId(customerId, productId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart item not found"));
    }

    private CartItemDto toDto(CartItem item) {
        return new CartItemDto(item.getProductId(), item.getQuantity());
    }
}
