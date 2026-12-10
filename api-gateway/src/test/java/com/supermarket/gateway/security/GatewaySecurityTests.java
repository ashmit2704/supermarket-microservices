package com.supermarket.gateway.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.config.EnableWebFlux;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerResponse;

import java.util.List;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.csrf;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockOidcLogin;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

@SpringJUnitConfig({GatewaySecurityTests.Config.class, GatewaySecurity.class, SharedIdentity.class,
    SessionController.class})
@ActiveProfiles("shared")
@TestPropertySource(properties = "supermarket.auth.admin-group=store-admins")
class GatewaySecurityTests {
    @Autowired
    private ApplicationContext context;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
    }

    @Test
    void cartOwnerCanReadAndCheckoutButAnotherCustomerCannot() {
        WebTestClient owner = client.mutateWith(mockOidcLogin().idToken(token -> token.subject("owner")));
        var session = owner.get().uri("/api/v1/session").exchange()
            .expectStatus().isOk().expectCookie().httpOnly("XSRF-TOKEN", false)
            .expectCookie().secure("XSRF-TOKEN", true)
            .expectBody(SharedIdentity.Session.class).returnResult();
        String cart = "/api/v1/carts/" + session.getResponseBody().customerId();
        String csrfToken = session.getResponseCookies().getFirst("XSRF-TOKEN").getValue();

        owner.get().uri(cart).exchange().expectStatus().isOk();
        owner.post().uri(cart + "/checkout").cookie("XSRF-TOKEN", csrfToken).header("X-XSRF-TOKEN", csrfToken)
            .exchange().expectStatus().isOk();
        owner.post().uri(cart + "/checkout").exchange().expectStatus().isForbidden();

        WebTestClient other = client.mutateWith(mockOidcLogin().idToken(token -> token.subject("other")));
        other.get().uri(cart).exchange().expectStatus().isForbidden();
        other.mutateWith(csrf()).post().uri(cart + "/checkout").exchange().expectStatus().isForbidden();
        client.get().uri(cart).exchange().expectStatus().isUnauthorized();
    }

    @Test
    void catalogIsPublicAndOnlyAdminsCanWrite() {
        client.get().uri("/api/v1/products").exchange().expectStatus().isOk();
        client.mutateWith(mockOidcLogin()).mutateWith(csrf()).post().uri("/api/v1/products")
            .exchange().expectStatus().isForbidden();
        client.mutateWith(mockOidcLogin().idToken(token -> token.claim("groups", List.of("store-admins"))))
            .mutateWith(csrf()).post().uri("/api/v1/products").exchange().expectStatus().isOk();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebFlux
    @EnableWebFluxSecurity
    static class Config {
        @Bean
        ReactiveClientRegistrationRepository registrations() {
            return new InMemoryReactiveClientRegistrationRepository(ClientRegistration.withRegistrationId("supermarket")
                .clientId("test-client")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("{baseUrl}/login/oauth2/code/{registrationId}")
                .scope("openid")
                .authorizationUri("https://issuer.example/authorize")
                .tokenUri("https://issuer.example/token")
                .jwkSetUri("https://issuer.example/jwks")
                .build());
        }

        @Bean
        RouterFunction<ServerResponse> routes() {
            return RouterFunctions.route()
                .GET("/api/v1/carts/{customerId}", request -> ServerResponse.ok().build())
                .POST("/api/v1/carts/{customerId}/checkout", request -> ServerResponse.ok().build())
                .GET("/api/v1/products", request -> ServerResponse.ok().build())
                .POST("/api/v1/products", request -> ServerResponse.ok().build())
                .build();
        }
    }
}
