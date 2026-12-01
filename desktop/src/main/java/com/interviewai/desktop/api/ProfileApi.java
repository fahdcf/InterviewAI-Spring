package com.interviewai.desktop.api;

import java.io.IOException;
import java.util.Map;

public class ProfileApi {

    private final ApiClient apiClient;

    public ProfileApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    public ProgressApi.Summary progress() throws IOException, InterruptedException {
        return apiClient.readJson("/api/v1/progress", ProgressApi.Summary.class);
    }

    public AccountSummary rename(String username) throws IOException, InterruptedException {
        return apiClient.writeJson("PATCH", "/api/v1/me", Map.of("username", username), AccountSummary.class);
    }

    public void changePassword(String current, String replacement) throws IOException, InterruptedException {
        apiClient.writeJson("PUT", "/api/v1/me/password",
                Map.of("currentPassword", current, "newPassword", replacement), Void.class);
    }

    public void delete(String password) throws IOException, InterruptedException {
        apiClient.writeJson("POST", "/api/v1/me/account-deletion", Map.of("password", password), Void.class);
    }
}
