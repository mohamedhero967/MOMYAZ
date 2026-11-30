package com.momyaz.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI momyazOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("MOMYAZ Smart Learning Platform API")
                        .version("1.0.0")
                        .description("REST API for the MOMYAZ React Web App and Flutter Mobile App. "
                                + "Includes JWT authentication with refresh token rotation & TOTP MFA, "
                                + "course management, assignments & grading, course-scoped RAG AI tutor, "
                                + "AI quiz generation, and LiveKit virtual classrooms.")
                        .contact(new Contact().name("MOMYAZ Backend Team")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME))
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Provide the JWT access token obtained from /api/v1/auth/login")));
    }
}
