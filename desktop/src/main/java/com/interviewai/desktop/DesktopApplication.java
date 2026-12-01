package com.interviewai.desktop;

import com.interviewai.desktop.api.ApiClient;
import com.interviewai.desktop.api.AdminApi;
import com.interviewai.desktop.api.AuthApi;
import com.interviewai.desktop.api.CourseJobApi;
import com.interviewai.desktop.api.DashboardApi;
import com.interviewai.desktop.api.HealthApi;
import com.interviewai.desktop.api.OnboardingApi;
import com.interviewai.desktop.api.PracticeApi;
import com.interviewai.desktop.api.ProgressApi;
import com.interviewai.desktop.api.ProfileApi;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.application.Application;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

// Creates the JavaFX window and the backend API clients used by its screens.
public class DesktopApplication extends Application {

    // Used when an alternate backend address has not been configured.
    private static final String DEFAULT_BACKEND_URL = "http://127.0.0.1:8080";

    // Run network tasks away from the JavaFX application thread.
    private final ExecutorService executor =
            new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16));
    private DesktopNavigator desktopNavigator;
    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    // One navigator owns the screens and shares the API clients.
    @Override
    public void start(Stage stage) {
        String backendAddress = System.getenv("INTERVIEWAI_API_URL");
        if (backendAddress == null || backendAddress.isBlank()) {
            backendAddress = DEFAULT_BACKEND_URL;
        }

        try {
            stage.setTitle("InterviewAI");
            ApiClient apiClient = new ApiClient(URI.create(backendAddress), httpClient);
            desktopNavigator =
                    new DesktopNavigator(
                            stage,
                            new AuthApi(apiClient),
                            new HealthApi(apiClient),
                            new DashboardApi(apiClient),
                            executor,
                            new OnboardingApi(apiClient),
                            new CourseJobApi(apiClient),
                            new PracticeApi(apiClient),
                            new ProgressApi(apiClient),
                            new ProfileApi(apiClient),
                            new AdminApi(apiClient),
                            backendAddress);
            desktopNavigator.showLogin("");
            stage.setMinWidth(420);
            stage.setMinHeight(440);
            stage.show();
        } catch (IllegalArgumentException exception) {
            Alert alert =
                    new Alert(
                            Alert.AlertType.ERROR,
                            "Set INTERVIEWAI_API_URL to a backend address such as "
                                    + DEFAULT_BACKEND_URL
                                    + ".");
            alert.setHeaderText("Invalid backend address");
            alert.showAndWait();
        }
    }

    // Dispose of the current screen before shutting down background work.
    @Override
    public void stop() {
        if (desktopNavigator != null) {
            desktopNavigator.dispose();
        }
        executor.shutdownNow();
        httpClient.shutdownNow();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
