package com.interviewai.desktop.api;

import com.interviewai.desktop.api.dto.OnboardingPreferences;

import java.io.IOException;
import java.nio.file.Path;

public class OnboardingApi {

    private static final String PATH = "/api/v1/me/onboarding";
    private final ApiClient apiClient;

    public OnboardingApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    public OnboardingPreferences load() throws IOException, InterruptedException {
        return apiClient.readJson(PATH, OnboardingPreferences.class);
    }

    public OnboardingPreferences save(OnboardingPreferences onboardingPreferences, Path cv)
            throws IOException, InterruptedException {
        return apiClient.uploadPreferences(PATH, onboardingPreferences, cv, OnboardingPreferences.class);
    }
}
