package com.supermarket.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationSuccessHandler;
import org.springframework.security.web.server.authentication.logout.RedirectServerLogoutSuccessHandler;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;

import java.net.URI;

@Configuration(proxyBeanMethods = false)
class GatewaySecurity {

    @Bean
    @Profile("!shared")
    SecurityWebFilterChain developmentSecurity(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
            .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
            .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
            .logout(ServerHttpSecurity.LogoutSpec::disable)
            .authorizeExchange(exchanges -> exchanges.anyExchange().permitAll())
            .build();
    }

    @Bean
    @Profile("shared")
    SecurityWebFilterChain sharedSecurity(ServerHttpSecurity http, SharedIdentity identity) {
        var csrf = new CookieServerCsrfTokenRepository();
        csrf.setCookieCustomizer(cookie -> cookie.httpOnly(false).secure(true).sameSite("Lax").path("/"));
        var logout = new RedirectServerLogoutSuccessHandler();
        logout.setLogoutSuccessUrl(URI.create("/"));

        return http.cors(Customizer.withDefaults())
            .csrf(spec -> spec.csrfTokenRepository(csrf)
                .csrfTokenRequestHandler(new ServerCsrfTokenRequestAttributeHandler()))
            .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)))
            .requestCache(ServerHttpSecurity.RequestCacheSpec::disable)
            .oauth2Login(login -> login.authenticationSuccessHandler(new RedirectServerAuthenticationSuccessHandler("/")))
            .logout(spec -> spec.logoutSuccessHandler(logout))
            .authorizeExchange(exchanges -> exchanges
                .pathMatchers("/oauth2/**", "/login/**", "/api/v1/session").permitAll()
                .pathMatchers(HttpMethod.GET, "/api/v1/products", "/api/v1/products/**",
                    "/api/v1/stocks", "/api/v1/stocks/**").permitAll()
                .pathMatchers("/api/v1/products", "/api/v1/products/**", "/api/v1/stocks", "/api/v1/stocks/**")
                    .access((auth, context) -> auth.map(user -> new AuthorizationDecision(identity.isAdmin(user))))
                .pathMatchers("/api/v1/carts/{customerId}", "/api/v1/carts/{customerId}/**")
                    .access((auth, context) -> auth.map(user -> new AuthorizationDecision(
                        context.getVariables().get("customerId") instanceof String customerId
                            && identity.ownsCart(user, customerId))))
                .anyExchange().denyAll())
            .build();
    }
}
