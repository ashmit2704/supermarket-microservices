package com.supermarket.billing;

import com.supermarket.billing.client.ShoppingClient;
import com.supermarket.billing.client.ShoppingClient.DeductionOutcome;
import com.supermarket.billing.client.ShoppingClient.StockLine;
import com.supermarket.billing.dto.BillingDtos.OrderReceiptDto;
import com.supermarket.billing.service.CheckoutService;
import com.supermarket.billing.service.CheckoutTransactions;
import com.supermarket.billing.service.CheckoutTransactions.CheckoutAttempt;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CheckoutServiceTests {

    private final CheckoutTransactions transactions = mock(CheckoutTransactions.class);
    private final ShoppingClient shopping = mock(ShoppingClient.class);
    private final CheckoutService checkout = new CheckoutService(transactions, shopping);
    private final UUID key = UUID.randomUUID();
    private final List<StockLine> lines = List.of(new StockLine(42L, 2));
    private final OrderReceiptDto receipt = new OrderReceiptDto("ORDER-1", Instant.EPOCH, new BigDecimal("30.00"), List.of());

    @Test
    void completedReplayDoesNotCallInventory() {
        when(transactions.prepare("alex", key)).thenReturn(new CheckoutAttempt(receipt, List.of()));

        assertEquals(receipt, checkout.checkout("alex", key.toString()));
        verifyNoInteractions(shopping);
    }

    @Test
    void retriesAnUnknownOutcomeWithTheSameKeyAndLines() {
        when(transactions.prepare("alex", key)).thenReturn(new CheckoutAttempt(null, lines));
        when(shopping.deductStock(key, lines))
            .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Lost response"))
            .thenReturn(DeductionOutcome.DEDUCTED);
        when(transactions.finish("alex", key, DeductionOutcome.DEDUCTED)).thenReturn(Optional.of(receipt));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ResponseStatusException.class,
            () -> checkout.checkout("alex", key.toString())).getStatusCode());
        verify(transactions, never()).finish(anyString(), any(), any());

        assertEquals(receipt, checkout.checkout("alex", key.toString()));
        verify(shopping, times(2)).deductStock(key, lines);
        verify(transactions).finish("alex", key, DeductionOutcome.DEDUCTED);
    }

    @Test
    void retriesTheSameOperationAfterBillingFinalizationFails() {
        when(transactions.prepare("alex", key)).thenReturn(new CheckoutAttempt(null, lines));
        when(shopping.deductStock(key, lines)).thenReturn(DeductionOutcome.DEDUCTED);
        when(transactions.finish("alex", key, DeductionOutcome.DEDUCTED))
            .thenThrow(new IllegalStateException("Billing commit failed"))
            .thenReturn(Optional.of(receipt));

        assertThrows(IllegalStateException.class, () -> checkout.checkout("alex", key.toString()));

        assertEquals(receipt, checkout.checkout("alex", key.toString()));
        verify(shopping, times(2)).deductStock(key, lines);
    }

    @Test
    void reportsRejectionAfterFinalizingItsDurableOutcome() {
        when(transactions.prepare("alex", key)).thenReturn(new CheckoutAttempt(null, lines));
        when(shopping.deductStock(key, lines)).thenReturn(DeductionOutcome.REJECTED);
        when(transactions.finish("alex", key, DeductionOutcome.REJECTED)).thenReturn(Optional.empty());

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
            () -> checkout.checkout("alex", key.toString())).getStatusCode());
        verify(transactions).finish("alex", key, DeductionOutcome.REJECTED);
    }

    @Test
    void rejectsNoncanonicalKeysBeforeCreatingAnAttempt() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
            () -> checkout.checkout("alex", "1-1-1-1-1")).getStatusCode());
        verifyNoInteractions(transactions, shopping);
    }
}
