package com.supermarket.billing.service;

import com.supermarket.billing.client.ShoppingClient;
import com.supermarket.billing.dto.BillingDtos.OrderReceiptDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class CheckoutService {

    private final CheckoutTransactions transactions;
    private final ShoppingClient shopping;

    @Transactional(propagation = Propagation.NEVER)
    public OrderReceiptDto checkout(String customerId, String idempotencyKey) {
        UUID key = parseKey(idempotencyKey);
        var attempt = transactions.prepare(customerId, key);
        if (attempt.receipt() != null) {
            return attempt.receipt();
        }
        var outcome = shopping.deductStock(key, attempt.lines());
        return transactions.finish(customerId, key, outcome)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Stock deduction was rejected"));
    }

    private UUID parseKey(String value) {
        try {
            UUID key = UUID.fromString(value == null ? "" : value);
            if (key.toString().equalsIgnoreCase(value)) {
                return key;
            }
        } catch (IllegalArgumentException ignored) {
            // UUID.fromString also accepts some noncanonical forms.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key must be a UUID");
    }
}
