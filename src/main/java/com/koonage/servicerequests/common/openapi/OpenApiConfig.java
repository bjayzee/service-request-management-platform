package com.koonage.servicerequests.common.openapi;

import java.util.Map;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";
    private static final String PROBLEM_SCHEMA = "Problem";
    private static final String PROBLEM_MEDIA_TYPE = "application/problem+json";

    @Bean
    OpenAPI srmpOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Koonage Service Request Management API")
                        .version("v1")
                        .description("""
                                Customers submit and track service requests; administrators assign, process and \
                                resolve them. Every status and assignment change is audited.

                                Authenticate with `POST /api/v1/auth/login`, then use **Authorize** with the \
                                returned access token. Errors use RFC 9457 problem details (`application/problem+json`) \
                                and include a `traceId`."""))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }

    /**
     * Adds the error responses common to every operation (400, 500; plus 401 and 403 when secured) and gives every
     * documented 4xx/5xx response the problem-details schema.
     */
    @Bean
    OpenApiCustomizer problemResponsesCustomizer() {
        return openApi -> {
            // Registered here rather than on the OpenAPI bean: springdoc rebuilds the scanned schemas.
            openApi.getComponents().addSchemas(PROBLEM_SCHEMA, problemSchema());
            if (openApi.getPaths() == null) {
                return;
            }
            openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                ApiResponses responses = operation.getResponses();
                addIfAbsent(responses, "400", "Malformed request or validation failure");
                if (isSecured(operation, openApi)) {
                    addIfAbsent(responses, "401", "Missing, invalid or expired access token");
                    addIfAbsent(responses, "403", "Authenticated user lacks the required role");
                }
                addIfAbsent(responses, "500", "Unexpected server failure");
                responses.forEach((code, response) -> {
                    if (code.startsWith("4") || code.startsWith("5")) {
                        response.setContent(problemContent());
                    }
                });
            }));
        };
    }

    private static boolean isSecured(Operation operation, OpenAPI openApi) {
        if (operation.getSecurity() != null) {
            return !operation.getSecurity().isEmpty();
        }
        return openApi.getSecurity() != null && !openApi.getSecurity().isEmpty();
    }

    private static void addIfAbsent(ApiResponses responses, String code, String description) {
        if (!responses.containsKey(code)) {
            responses.addApiResponse(code, new ApiResponse().description(description));
        }
    }

    private static Content problemContent() {
        return new Content().addMediaType(PROBLEM_MEDIA_TYPE,
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_SCHEMA)));
    }

    @SuppressWarnings("rawtypes")
    private static Schema problemSchema() {
        ObjectSchema violation = new ObjectSchema();
        violation.setProperties(Map.of(
                "field", new StringSchema().example("title"),
                "message", new StringSchema().example("size must be between 5 and 150")));
        ObjectSchema problem = new ObjectSchema();
        problem.description("RFC 9457 problem details");
        problem.addProperty("type", new StringSchema().example("about:blank"));
        problem.addProperty("title", new StringSchema().example("Bad Request"));
        problem.addProperty("status", new IntegerSchema().example(400));
        problem.addProperty("detail", new StringSchema().example("Request validation failed"));
        problem.addProperty("instance", new StringSchema().example("/api/v1/requests"));
        problem.addProperty("traceId", new StringSchema().example("3f1c2a9e-8b7d-4c1e-9a55-2b6f0d4e7c11"));
        problem.addProperty("errors", new ArraySchema().items(violation)
                .description("Field-level validation errors, when applicable"));
        return problem;
    }
}
