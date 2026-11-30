package com.interviewai.desktop.api;

import java.io.IOException;
import java.util.Map;

public class AuthApi {

    private final ApiClient apiClient;

    public AuthApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    public AccountSummary login(String identifier, String password) throws IOException, InterruptedException {
        ApiClient.Credential attempt = apiClient.beginLogin();
        LoginResponse response = apiClient.writePublicJson("/api/v1/auth/login",
                Map.of("identifier", identifier, "password", password), LoginResponse.class);
        AccountSummary account = response == null ? null : response.account();
        if (account == null || account.getId() < 1 || account.getUsername() == null || !"Bearer".equals(response.tokenType())
                || response.accessToken() == null || response.accessToken().isBlank()) {
            throw new IOException("The backend did not return sign-in credentials.");
        }
        if (Thread.currentThread().isInterrupted() || !apiClient.storeToken(attempt, response.accessToken())) {
            throw new InterruptedException("Sign-in was cancelled.");
        }
        return account;
    }

    public void register(String username, String email, String password) throws IOException, InterruptedException {
        apiClient.writePublicJson("/api/v1/auth/register",
                Map.of("username", username, "email", email, "password", password), AccountSummary.class);
    }

    public boolean logout() throws InterruptedException {
        try {
            apiClient.revokeAccessToken();
            return true;
        } catch (IOException unsuccessful) {
            return false;
        }
    }

    public void clearAuthentication() {
        apiClient.clearAuthentication();
    }

    private record LoginResponse(String accessToken, String tokenType, String expiresAt, AccountSummary account) {
    }
}
