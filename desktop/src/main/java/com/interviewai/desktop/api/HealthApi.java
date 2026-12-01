package com.interviewai.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;

// Interprets the backend probe for the desktop connection screen.
public class HealthApi {

    // Uses the same connection configuration as the other desktop API clients.
    private final ApiClient apiClient;

    public HealthApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // The public health route can answer before the desktop has a bearer token.
    public boolean isBackendUp() throws IOException, InterruptedException {
        JsonNode response = apiClient.getJson("/api/v1/health");
        // Treat only the expected health status as ready.
        return response != null && "UP".equals(response.path("status").asText());
    }
}
