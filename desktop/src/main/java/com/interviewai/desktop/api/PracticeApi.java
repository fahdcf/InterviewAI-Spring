package com.interviewai.desktop.api;

import com.interviewai.desktop.api.dto.AttemptResult;
import com.interviewai.desktop.api.dto.PracticeQuestion;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Used by the desktop for lessons, review, and grading operations.
public class PracticeApi {

    private final ApiClient apiClient;

    public PracticeApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // Selects chapter practice, chapter review, or course-wide review.
    public List<PracticeQuestion> questions(int courseId, Integer chapterId, boolean review)
            throws IOException, InterruptedException {
        String path;
        if (chapterId == null) {
            path = "/api/v1/courses/" + courseId + "/review";
        } else {
            path = "/api/v1/chapters/" + chapterId + (review ? "/review" : "/questions");
        }
        return List.of(apiClient.readJson(path, PracticeQuestion[].class));
    }

    // The request ID stays stable while the desktop retries a submission.
    public AttemptResult submit(
            int questionId, String mode, String answer, boolean skip, UUID requestId)
            throws IOException, InterruptedException {
        return apiClient.writeJson(
                "POST",
                "/api/v1/questions/" + questionId + "/attempts",
                Map.of("mode", mode, "answer", answer, "skip", skip, "requestId", requestId),
                AttemptResult.class);
    }

    // Loads a previously submitted attempt during background grading.
    public AttemptResult attempt(long id) throws IOException, InterruptedException {
        return apiClient.readJson("/api/v1/attempts/" + id, AttemptResult.class);
    }

    // The backend requires the question and its graded attempt.
    public String explain(int questionId, long attemptId) throws IOException, InterruptedException {
        Explanation explanation =
                apiClient.writeJson(
                        "POST",
                        "/api/v1/questions/" + questionId + "/explanations",
                        Map.of("attemptId", attemptId),
                        Explanation.class,
                        Duration.ofSeconds(35));
        return explanation.explanation();
    }

    public record Explanation(String explanation) {}
}
