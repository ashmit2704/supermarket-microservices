package com.supermarket.inventory.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@Profile("shared")
public class StockOperationAccess {

    private final byte[] expected;

    public StockOperationAccess(@Value("${supermarket.inventory-operation-token}") String token) {
        if (token.length() < 32 || token.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("INVENTORY_OPERATION_TOKEN must contain at least 32 non-whitespace characters");
        }
        expected = token.getBytes(StandardCharsets.UTF_8);
    }

    public void requireToken(String supplied) {
        if (supplied == null || !MessageDigest.isEqual(expected, supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Inventory operation credentials are required");
        }
    }
}
