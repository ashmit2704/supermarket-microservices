package com.supermarket.gateway.security;

import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@RestController
@Profile("shared")
class SessionController {

    private final SharedIdentity identity;

    SessionController(SharedIdentity identity) {
        this.identity = identity;
    }

    @GetMapping("/api/v1/session")
    Mono<ResponseEntity<SharedIdentity.Session>> currentSession(ServerWebExchange exchange) {
        Mono<CsrfToken> csrf = exchange.getRequiredAttribute(CsrfToken.class.getName());
        return csrf.then(Mono.defer(() -> exchange.getPrincipal()
            .ofType(Authentication.class)
            .map(identity::session)
            .defaultIfEmpty(identity.session(null))
            .map(session -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(session))));
    }
}
