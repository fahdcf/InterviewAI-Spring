package com.interviewai.desktop.api;

import com.interviewai.desktop.api.dto.DashboardResponse;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

// Loads the dashboard and persists the candidate's navigation selection.
public class DashboardApi {

    private final ApiClient apiClient;

    public DashboardApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // Course choices, the active lesson, and study totals come back together.
    public DashboardResponse load() throws IOException, InterruptedException {
        return apiClient.readJson("/api/v1/dashboard", DashboardResponse.class);
    }

    // A course can be saved without a chapter selection.
    public void saveLocation(int courseId, Integer chapterId)
            throws IOException, InterruptedException {
        Map<String, Object> location = new HashMap<>();
        location.put("courseId", courseId);
        // Send null when the candidate has selected a course without a chapter.
        location.put("chapterId", chapterId);
        apiClient.writeJson("PUT", "/api/v1/me/navigation", location, Void.class);
    }
}
