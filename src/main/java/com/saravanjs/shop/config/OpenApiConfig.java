package com.saravanjs.shop.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springdoc.core.customizers.OpenApiCustomizer;

@Configuration
public class OpenApiConfig {
    @Bean
    OpenAPI shoppingCartApi(Environment environment) {
        if (environment.matchesProfiles("local-noauth")) {
            return new OpenAPI().info(new Info().title("Shopping Cart API - Local Test Mode").version("1.0")
                    .description("Local testing only: no login or role checks. All writes are audited as system."));
        }
        return new OpenAPI()
                .info(new Info().title("Shopping Cart API").version("1.0")
                        .description("JPA master-detail shopping cart with Maker (kannan) and Checker (rakesh). "
                                + "Authenticate using your configured local password. "
                                + "Only the maker can create, edit or delete drafts; only the checker can approve, checkout or change status."))
                .components(new Components().addSecuritySchemes("basicAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("basic")))
                .addSecurityItem(new SecurityRequirement().addList("basicAuth"));
    }

    @Bean
    OpenApiCustomizer documentRoles(Environment environment) {
        return api -> api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
            if (environment.matchesProfiles("local-noauth")) {
                operation.setDescription("Local testing mode: no login required; updates are audited as system.");
                return;
            }
            String roles = switch (method) {
                case GET -> "MAKER or CHECKER";
                case PATCH -> "CHECKER";
                case POST -> path.endsWith("/approve") || path.endsWith("/checkout") ? "CHECKER" : "MAKER";
                default -> "MAKER";
            };
            String description = operation.getDescription();
            operation.setDescription((description == null ? "" : description + "\n\n") + "Required role: " + roles + ".");
            operation.addExtension("x-required-roles", roles);
            operation.getResponses().addApiResponse("401", new io.swagger.v3.oas.models.responses.ApiResponse().description("Unauthenticated"));
            operation.getResponses().addApiResponse("403", new io.swagger.v3.oas.models.responses.ApiResponse().description("Insufficient role"));
        }));
    }
}
