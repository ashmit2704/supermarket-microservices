package com.supermarket.billing;

import com.supermarket.billing.client.ShoppingClient;
import com.supermarket.billing.client.ShoppingClient.ProductSnapshot;
import com.supermarket.billing.client.ShoppingClient.StockAvailability;
import com.supermarket.billing.entity.CartItem;
import com.supermarket.billing.repository.CartItemRepository;
import com.supermarket.billing.service.CartService;
import com.supermarket.billing.service.CartCheckoutGuard;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CartServiceTests {

    static final long PRODUCT_ID = 42;
    static final ProductSnapshot PRODUCT = new ProductSnapshot(PRODUCT_ID, "AUDIO-42", "Headphones",
        new BigDecimal("1499.00"), "INR", true);

    private final CartItemRepository items = mock(CartItemRepository.class);
    private final ShoppingClient shopping = mock(ShoppingClient.class);
    private final CartService carts = new CartService(items, shopping, mock(CartCheckoutGuard.class));

    @Test
    void addsToAnExistingQuantityOnlyWithinAvailableStock() {
        CartItem item = CartItem.builder().customerId("alex").productId(PRODUCT_ID).quantity(2).build();
        when(items.findByCustomerIdAndProductId("alex", PRODUCT_ID)).thenReturn(Optional.of(item));
        when(items.save(item)).thenReturn(item);
        when(shopping.getProduct(PRODUCT_ID)).thenReturn(PRODUCT);
        when(shopping.getStock(PRODUCT_ID)).thenReturn(new StockAvailability(PRODUCT_ID, 3));

        assertEquals(3, carts.add("alex", PRODUCT_ID, 1).quantity());
        var error = assertThrows(ResponseStatusException.class, () -> carts.add("alex", PRODUCT_ID, 1));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(3, item.getQuantity());
        verify(items).save(item);
    }

    @Test
    void rejectsAnUnavailableProductBeforeReadingStock() {
        when(shopping.getProduct(PRODUCT_ID)).thenReturn(new ProductSnapshot(PRODUCT_ID, PRODUCT.sku(),
            PRODUCT.name(), PRODUCT.unitPrice(), PRODUCT.currency(), false));

        var error = assertThrows(ResponseStatusException.class, () -> carts.add("alex", PRODUCT_ID, 1));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verify(shopping, never()).getStock(PRODUCT_ID);
        verify(items, never()).save(any());
    }

    @Test
    void allowsRemovingAnItemWithoutCallingOtherServices() {
        CartItem item = CartItem.builder().customerId("alex").productId(PRODUCT_ID).quantity(2).build();
        when(items.findByCustomerIdAndProductId("alex", PRODUCT_ID)).thenReturn(Optional.of(item));

        carts.remove("alex", PRODUCT_ID);

        verify(items).delete(item);
        verifyNoInteractions(shopping);
    }
}
