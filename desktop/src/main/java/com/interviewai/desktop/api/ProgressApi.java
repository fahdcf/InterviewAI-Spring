package com.interviewai.desktop.api;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Loads the progress view and sends goal and quest actions.
public class ProgressApi {

    private final ApiClient apiClient;

    public ProgressApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // Collects the summary, goals, quests, and leaderboard for the screen.
    public Page load() throws IOException, InterruptedException {
        return new Page(
                apiClient.readJson("/api/v1/progress", Summary.class),
                List.of(apiClient.readJson("/api/v1/goals", Goal[].class)),
                List.of(apiClient.readJson("/api/v1/quests", Quest[].class)),
                List.of(apiClient.readJson("/api/v1/leaderboard", Ranking[].class)));
    }

    public void addGoal(String name, String type, int target)
            throws IOException, InterruptedException {
        apiClient.writeJson(
                "POST",
                "/api/v1/goals",
                Map.of("name", name, "type", type, "target", target),
                Void.class);
    }

    // Preserves the selected goal ID while submitting the edited values.
    public void updateGoal(int id, String name, String type, int target)
            throws IOException, InterruptedException {
        apiClient.writeJson(
                "PATCH",
                "/api/v1/goals/" + id,
                Map.of("name", name, "type", type, "target", target),
                Void.class);
    }

    public void removeGoal(int id) throws IOException, InterruptedException {
        apiClient.writeJson("DELETE", "/api/v1/goals/" + id, Map.of(), Void.class);
    }

    // Sends a request ID so a timed-out reward claim can be replayed.
    public void claim(String type, UUID requestId) throws IOException, InterruptedException {
        apiClient.writeJson(
                "POST",
                "/api/v1/quests/" + type + "/claims",
                Map.of("requestId", requestId),
                Void.class);
    }

    public record Page(
            Summary summary, List<Goal> goals, List<Quest> quests, List<Ranking> leaderboard) {}

    public record Summary(
            long totalXp,
            int streak,
            int answered,
            int correct,
            int completedChapters,
            int totalCourses,
            long estimatedMinutes,
            List<DailyXp> recentXp) {}

    // Each chart row carries a calendar label and the XP for that day.
    public record DailyXp(String date, long xp) {}

    public record Goal(
            int id, String name, String type, int target,
                    // The stored baseline lets the service measure progress since the goal began.
                    int startValue, long currentValue) {}

    public record Quest(
            String type,
            int current,
            int target,
            int reward,
            boolean claimed,
            boolean available,
            String resetsAt) {}

    public record Ranking(String username, long xp) {}
}
