package com.supermarket.gateway.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;

@Component
@Profile("shared")
class SharedIdentity {

    private final String adminGroup;

    SharedIdentity(@Value("${supermarket.auth.admin-group}") String adminGroup) {
        if (adminGroup.isBlank()) {
            throw new IllegalArgumentException("OIDC_ADMIN_GROUP is required in shared mode");
        }
        this.adminGroup = adminGroup;
    }

    Session session(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof OidcUser user)) {
            return new Session(true, null, false);
        }
        byte[] subject = (user.getIssuer() + "\n" + user.getSubject()).getBytes(StandardCharsets.UTF_8);
        String customerId;
        try {
            customerId = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(MessageDigest.getInstance("SHA-256").digest(subject));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
        Object groups = user.getIdToken().getClaims().get("groups");
        return new Session(true, customerId, groups instanceof List<?> values && values.contains(adminGroup));
    }

    boolean isAdmin(Authentication authentication) {
        return session(authentication).admin();
    }

    boolean ownsCart(Authentication authentication, String customerId) {
        return customerId != null && customerId.equals(session(authentication).customerId());
    }

    record Session(boolean shared, String customerId, boolean admin) {}
}
