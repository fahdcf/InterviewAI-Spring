package com.interviewai.desktop.api;

import com.interviewai.desktop.api.dto.OnboardingPreferences;

import java.io.IOException;
import java.nio.file.Path;

// Reads and saves the candidate's onboarding form.
public class OnboardingApi {

    // Browse and save operations share the onboarding endpoint.
    private static final String PATH = "/api/v1/me/onboarding";
    private final ApiClient apiClient;

    public OnboardingApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // The backend can return an empty response for a new account.
    public OnboardingPreferences load() throws IOException, InterruptedException {
        return apiClient.readJson(PATH, OnboardingPreferences.class);
    }

    // The preferences and optional file are sent as multipart data.
    public OnboardingPreferences save(OnboardingPreferences onboardingPreferences, Path cv)
            throws IOException, InterruptedException {
        return apiClient.uploadPreferences(
                PATH, onboardingPreferences, cv, OnboardingPreferences.class);
    }
}
