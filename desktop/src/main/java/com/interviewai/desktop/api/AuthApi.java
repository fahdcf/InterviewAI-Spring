package com.interviewai.desktop.api;

import java.io.IOException;
import java.util.Map;

// Handles desktop sign-in, registration, and local sign-out.
public class AuthApi {

    private final ApiClient apiClient;

    public AuthApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // Validate the response before allowing the new token to become active.
    public AccountSummary login(String identifier, String password)
            throws IOException, InterruptedException {
        ApiClient.Credential attempt = apiClient.beginLogin();
        LoginResponse loginResponse =
                apiClient.writePublicJson(
                        "/api/v1/auth/login",
                        Map.of("identifier", identifier, "password", password),
                        LoginResponse.class);
        AccountSummary accountSummary = loginResponse == null ? null : loginResponse.account();
        if (accountSummary == null
                || accountSummary.getId() < 1
                || accountSummary.getUsername() == null
                || !"Bearer".equals(loginResponse.tokenType())
                || loginResponse.accessToken() == null
                || loginResponse.accessToken().isBlank()) {
            throw new IOException("The backend did not return sign-in credentials.");
        }
        if (Thread.currentThread().isInterrupted()
                || !apiClient.storeToken(attempt, loginResponse.accessToken())) {
            throw new InterruptedException("Sign-in was cancelled.");
        }
        return accountSummary;
    }

    // Creating an account is a public call that leaves the user on the sign-in flow.
    public void register(String username, String email, String password)
            throws IOException, InterruptedException {
        apiClient.writePublicJson(
                "/api/v1/auth/register",
                Map.of("username", username, "email", email, "password", password),
                AccountSummary.class);
    }

    // Sign-out removes the bearer credential held by this client.
    public void logout() {
        clearAuthentication();
    }

    public void clearAuthentication() {
        apiClient.clearAuthentication();
    }

    // The backend response carries both the credential and the account summary.
    private record LoginResponse(
            String accessToken, String tokenType, String expiresAt, AccountSummary account) {}
}
