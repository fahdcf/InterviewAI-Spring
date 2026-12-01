package com.interviewai.desktop.feature.onboarding;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.CourseJobApi;
import com.interviewai.desktop.api.dto.CourseJobStatus;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.util.Duration;

import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;

// Displays generation progress and polls the current job.
public class CourseWaitingController extends ScreenController {

    private final AccountSummary accountSummary;
    private final CourseJobApi courseJobApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;
    // A pause between requests keeps the UI responsive without continuous polling.
    private final PauseTransition nextPoll = new PauseTransition(Duration.seconds(2));

    @FXML private Label statusLabel;
    @FXML private ProgressBar progress;
    @FXML private Button retryButton;

    private CourseJobStatus courseJobStatus;
    // Retain the retry request ID until a job status comes back.
    private UUID retryRequest;
    private boolean closed;

    public CourseWaitingController(
            AccountSummary accountSummary,
            CourseJobApi courseJobApi,
            DesktopNavigator desktopNavigator,
            Executor executor,
            CourseJobStatus courseJobStatus) {
        this.accountSummary = accountSummary;
        this.courseJobApi = courseJobApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
        this.courseJobStatus = courseJobStatus;
    }

    @FXML
    private void initialize() {
        nextPoll.setOnFinished(event -> refresh());
        if (courseJobStatus == null) {
            refresh();
        } else {
            display(courseJobStatus);
        }
    }

    @FXML
    private void retry() {
        if (courseJobStatus != null && isStopped(courseJobStatus)) {
            long id = courseJobStatus.getId();
            if (retryRequest == null) {
                retryRequest = UUID.randomUUID();
            }
            UUID request = retryRequest;
            load(() -> courseJobApi.retry(id, request));
        } else {
            refresh();
        }
    }

    // Stop the scheduled refresh when the user leaves the waiting screen.
    @Override
    public void dispose() {
        super.dispose();
        closed = true;
        nextPoll.stop();
    }

    @FXML
    private void back() {
        closed = true;
        nextPoll.stop();
        desktopNavigator.showDashboard(accountSummary);
    }

    private void refresh() {
        if (courseJobStatus == null) {
            load(courseJobApi::latest);
        } else {
            long id = courseJobStatus.getId();
            load(() -> courseJobApi.get(id));
        }
    }

    private void load(Callable<CourseJobStatus> loadCourseJobStatus) {
        retryButton.setDisable(true);
        Task<CourseJobStatus> courseJobStatusTask =
                new Task<>() {
                    @Override
                    protected CourseJobStatus call() throws Exception {
                        return loadCourseJobStatus.call();
                    }
                };
        courseJobStatusTask.setOnSucceeded(
                event -> {
                    if (!closed) {
                        display(courseJobStatusTask.getValue());
                    }
                });
        courseJobStatusTask.setOnFailed(
                event -> {
                    if (closed) {
                        return;
                    }
                    if (courseJobStatusTask.getException() instanceof ApiException error
                            && error.getStatus() == 401) {
                        closed = true;
                        desktopNavigator.showLogin("Sign in again to continue.");
                        return;
                    }
                    statusLabel.setText(
                            courseJobStatusTask.getException() instanceof ApiException error
                                    ? error.getMessage()
                                    : "Could not reach the backend. Check the connection and retry.");
                    retryButton.setDisable(false);
                });
        submit(courseJobStatusTask, executor);
    }

    // The job state determines when to poll again, allow a retry, or leave the screen.
    private void display(CourseJobStatus latestCourseJobStatus) {
        courseJobStatus = latestCourseJobStatus;
        if (courseJobStatus == null) {
            progress.setProgress(0);
            statusLabel.setText(
                    "No courses are being generated. Start from Interview preferences.");
            retryButton.setDisable(false);
            return;
        }
        retryRequest = null;
        statusLabel.setText(courseJobStatus.getMessage());
        progress.setProgress(courseJobStatus.getProgress() / 100.0);
        switch (courseJobStatus.getStatus()) {
            case "QUEUED", "RUNNING" -> {
                retryButton.setDisable(true);
                nextPoll.playFromStart();
            }
            case "SUCCEEDED" ->
                    Platform.runLater(
                            () -> {
                                if (!closed) {
                                    back();
                                }
                            });
            default -> retryButton.setDisable(false);
        }
    }

    private boolean isStopped(CourseJobStatus courseJobStatus) {
        return "FAILED".equals(courseJobStatus.getStatus())
                || "INTERRUPTED".equals(courseJobStatus.getStatus());
    }
}
