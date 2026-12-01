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
        LoginResponse loginResponse = apiClient.writePublicJson("/api/v1/auth/login",
                Map.of("identifier", identifier, "password", password), LoginResponse.class);
        AccountSummary accountSummary = loginResponse == null ? null : loginResponse.account();
        if (accountSummary == null || accountSummary.getId() < 1 || accountSummary.getUsername() == null
                || !"Bearer".equals(loginResponse.tokenType())
                || loginResponse.accessToken() == null || loginResponse.accessToken().isBlank()) {
            throw new IOException("The backend did not return sign-in credentials.");
        }
        if (Thread.currentThread().isInterrupted() || !apiClient.storeToken(attempt, loginResponse.accessToken())) {
            throw new InterruptedException("Sign-in was cancelled.");
        }
        return accountSummary;
    }

    public void register(String username, String email, String password) throws IOException, InterruptedException {
        apiClient.writePublicJson("/api/v1/auth/register",
                Map.of("username", username, "email", email, "password", password), AccountSummary.class);
    }

    public void logout() {
        clearAuthentication();
    }

    public void clearAuthentication() {
        apiClient.clearAuthentication();
    }

    private record LoginResponse(String accessToken, String tokenType, String expiresAt, AccountSummary account) {
    }
}
