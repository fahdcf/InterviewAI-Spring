package com.interviewai.desktop.api;

import com.interviewai.desktop.api.dto.CourseJobStatus;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

// Exposes the async course job operations used by the desktop.
public class CourseJobApi {

    private static final String PATH = "/api/v1/course-jobs";
    private final ApiClient apiClient;

    public CourseJobApi(ApiClient apiClient) {
        this.apiClient = apiClient;
    }

    // Receives the generation request ID from the screen so retries can reuse it.
    public CourseJobStatus start(UUID requestId) throws IOException, InterruptedException {
        return apiClient.writeJson(
                "POST", PATH, Map.of("requestId", requestId), CourseJobStatus.class);
    }

    // Associates a new submission with the previous stopped job.
    public CourseJobStatus retry(long jobId, UUID requestId)
            throws IOException, InterruptedException {
        return apiClient.writeJson(
                "POST",
                PATH + "/" + jobId + "/retry",
                Map.of("requestId", requestId),
                CourseJobStatus.class);
    }

    // The waiting screen calls this to poll one job.
    public CourseJobStatus get(long jobId) throws IOException, InterruptedException {
        return apiClient.readJson(PATH + "/" + jobId, CourseJobStatus.class);
    }

    // A missing body means there is no job for the current account.
    public CourseJobStatus latest() throws IOException, InterruptedException {
        return apiClient.readJson(PATH + "/latest", CourseJobStatus.class);
    }
}
