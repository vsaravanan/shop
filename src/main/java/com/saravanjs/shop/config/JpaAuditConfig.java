package com.saravanjs.shop.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Optional;

@Configuration
@EnableJpaAuditing(auditorAwareRef = "currentAuditor", dateTimeProviderRef = "auditTimestampProvider", modifyOnCreate = true)
public class JpaAuditConfig {

    @Bean
    DateTimeProvider auditTimestampProvider() {
        return () -> Optional.of(Instant.now());
    }

    @Bean
    AuditorAware<String> currentAuditor(Environment environment) {
        if (environment.matchesProfiles("local-noauth")) {
            return () -> Optional.of("System");
        }
        return () -> Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .filter(Authentication::isAuthenticated)
                .filter(auth -> !(auth instanceof AnonymousAuthenticationToken))
                .map(Authentication::getName);
    }
}

