package com.interviewai.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

// Adds API metadata and bearer authentication to the generated OpenAPI document.
@Configuration
public class ApiDocumentationConfig {

    // Defines the name and authentication scheme used in the API contract.
    @Bean
    OpenAPI apiDescription() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("InterviewAI API")
                                .version("v1")
                                .description(
                                        """
                        Send the access token returned by login as Authorization: Bearer <access token>.
                        Course jobs use QUEUED, RUNNING, SUCCEEDED, FAILED and INTERRUPTED states.
                        Attempts use QUEUED, RUNNING, GRADED and FAILED states. Poll until a terminal state.
                        Reuse the same requestId when retrying an operation after a lost response.
                        Admin lists use zero-based pages of 20 items ordered by descending ID.
                        Resource IDs are restricted to the signed-in owner or an authorized administrator.
                        """))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        "bearerAuth",
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT"))
                                .addSchemas(
                                        "ApiError",
                                        new ObjectSchema()
                                                .addProperty("message", new StringSchema())
                                                .required(List.of("message"))));
    }

    // Adds the response details clients need when interpreting errors or async status.
    @Bean
    OpenApiCustomizer apiBehavior() {
        return api -> {
            for (Map.Entry<String, PathItem> path : api.getPaths().entrySet()) {
                boolean anonymous =
                        path.getKey().equals("/api/v1/health")
                                || path.getKey().equals("/api/v1/auth/login")
                                || path.getKey().equals("/api/v1/auth/register");
                for (Map.Entry<PathItem.HttpMethod, Operation> entry :
                        path.getValue().readOperationsMap().entrySet()) {
                    Operation operation = entry.getValue();
                    operation.setSecurity(
                            anonymous
                                    ? List.of()
                                    : List.of(new SecurityRequirement().addList("bearerAuth")));
                    if (entry.getKey() != PathItem.HttpMethod.GET) {
                        operation.getResponses().putIfAbsent("400", error("Invalid request"));
                        operation
                                .getResponses()
                                .putIfAbsent(
                                        "409", error("The operation conflicts with current state"));
                    }
                    operation
                            .getResponses()
                            .putIfAbsent(
                                    "401", error("Sign-in is required or credentials are invalid"));
                    operation.getResponses().putIfAbsent("403", error("Permission is missing"));
                    operation
                            .getResponses()
                            .putIfAbsent("404", error("The resource is unavailable"));
                }
            }
            Operation attempt = api.getPaths().get("/api/v1/questions/{id}/attempts").getPost();
            attempt.getResponses()
                    .addApiResponse(
                            "202", response("Answer queued for grading", "AttemptResponse"));
            api.getPaths()
                    .get("/api/v1/course-jobs/latest")
                    .getGet()
                    .getResponses()
                    .addApiResponse(
                            "204", new ApiResponse().description("No job has been created"));
            api.getPaths()
                    .get("/api/v1/me/onboarding")
                    .getGet()
                    .getResponses()
                    .addApiResponse(
                            "204",
                            new ApiResponse().description("Preferences have not been saved"));
            setStates(
                    api,
                    "CourseJob",
                    List.of("QUEUED", "RUNNING", "SUCCEEDED", "FAILED", "INTERRUPTED"));
            setStates(api, "AttemptResponse", List.of("QUEUED", "RUNNING", "GRADED", "FAILED"));
        };
    }

    // Documents the permitted job or attempt states in the corresponding schema.
    private void setStates(OpenAPI api, String name, List<String> states) {
        Schema<?> schema = api.getComponents().getSchemas().get(name);
        schema.getProperties().put("status", new StringSchema()._enum(states));
    }

    // Reuses a consistent response description for API errors.
    private ApiResponse error(String message) {
        return response(message, "ApiError");
    }

    private ApiResponse response(String message, String schema) {
        return new ApiResponse()
                .description(message)
                .content(
                        new Content()
                                .addMediaType(
                                        "application/json",
                                        new io.swagger.v3.oas.models.media.MediaType()
                                                .schema(
                                                        new Schema<>()
                                                                .$ref(
                                                                        "#/components/schemas/"
                                                                                + schema))));
    }
}
