package com.interviewai.desktop.api;

import java.io.IOException;
import java.util.Map;

// Connects the account settings screen to backend profile operations.
public class ProfileApi {

    private final ApiClient apiClient;

    public ProfileApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // Reads the learning totals shown beside account settings.
    public ProgressApi.Summary progress() throws IOException, InterruptedException {
        return apiClient.readJson("/api/v1/progress", ProgressApi.Summary.class);
    }

    // Uses the returned account to display the updated username.
    public AccountSummary rename(String username) throws IOException, InterruptedException {
        return apiClient.writeJson(
                "PATCH", "/api/v1/me", Map.of("username", username), AccountSummary.class);
    }

    // Send the current password along with its replacement.
    public void changePassword(String current, String replacement)
            throws IOException, InterruptedException {
        apiClient.writeJson(
                "PUT",
                "/api/v1/me/password",
                Map.of("currentPassword", current, "newPassword", replacement),
                Void.class);
    }

    // Deletion passes the current password for confirmation.
    public void delete(String password) throws IOException, InterruptedException {
        apiClient.writeJson(
                "POST", "/api/v1/me/account-deletion", Map.of("password", password), Void.class);
    }
}
