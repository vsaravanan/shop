package com.saravanjs.shop.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/** Temporary development mode. Never use for shared or deployed environments. */
@Slf4j
@Configuration
@Profile("local-noauth")
public class LocalNoAuthConfig {

    @Bean
    UserDetailsService users() {
        // No login accounts or generated default password in this mode.
        return new InMemoryUserDetailsManager();
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain localSecurityFilterChain(HttpSecurity http,
            @Value("${server.address:}") String address) throws Exception {
        if (!"127.0.0.1".equals(address)) {
            throw new IllegalStateException("local-noauth requires server.address=127.0.0.1");
        }
        log.warn("LOCAL TEST MODE: authentication and role checks are disabled; writes are audited as System.");
        return http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/**", "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**")
                        .access((authentication, context) -> {
                            var request = context.getRequest();
                            // Restrict to direct loopback requests; reject remote/cross-origin browser calls.
                            var origin = request.getHeader("Origin");
                            var expectedOrigin = request.getScheme() + "://" + request.getServerName()
                                    + ":" + request.getServerPort();
                            var localHost = "localhost".equalsIgnoreCase(request.getServerName())
                                    || "127.0.0.1".equals(request.getServerName());
                            return new AuthorizationDecision("127.0.0.1".equals(request.getRemoteAddr())
                                    && localHost && (origin == null || origin.equals(expectedOrigin)));
                        })
                        .anyRequest().denyAll())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .build();
    }
}
