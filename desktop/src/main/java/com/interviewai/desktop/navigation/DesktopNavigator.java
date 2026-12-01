package com.interviewai.desktop.navigation;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.api.AdminApi;
import com.interviewai.desktop.api.AuthApi;
import com.interviewai.desktop.api.CourseJobApi;
import com.interviewai.desktop.api.DashboardApi;
import com.interviewai.desktop.api.HealthApi;
import com.interviewai.desktop.api.OnboardingApi;
import com.interviewai.desktop.api.PracticeApi;
import com.interviewai.desktop.api.ProgressApi;
import com.interviewai.desktop.api.ProfileApi;
import com.interviewai.desktop.api.dto.CourseJobStatus;
import com.interviewai.desktop.feature.admin.AdminController;
import com.interviewai.desktop.feature.auth.LoginController;
import com.interviewai.desktop.feature.auth.RegisterController;
import com.interviewai.desktop.feature.connection.ConnectionController;
import com.interviewai.desktop.feature.dashboard.DashboardController;
import com.interviewai.desktop.feature.onboarding.OnboardingController;
import com.interviewai.desktop.feature.onboarding.CourseWaitingController;
import com.interviewai.desktop.feature.practice.PracticeController;
import com.interviewai.desktop.feature.progress.ProgressController;
import com.interviewai.desktop.feature.profile.ProfileController;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.concurrent.Executor;

// Creates each screen and replaces the content of the main window.
public class DesktopNavigator {

    private final Stage stage;
    private ScreenController currentScreenController;
    private final AuthApi authApi;
    private final HealthApi healthApi;
    private final DashboardApi dashboardApi;
    private final OnboardingApi onboardingApi;
    private final CourseJobApi courseJobApi;
    private final PracticeApi practiceApi;
    private final ProgressApi progressApi;
    private final ProfileApi profileApi;
    private final AdminApi adminApi;
    private final Executor executor;
    private final String backendAddress;

    public DesktopNavigator(
            Stage stage,
            AuthApi authApi,
            HealthApi healthApi,
            DashboardApi dashboardApi,
            Executor executor,
            OnboardingApi onboardingApi,
            CourseJobApi courseJobApi,
            PracticeApi practiceApi,
            ProgressApi progressApi,
            ProfileApi profileApi,
            AdminApi adminApi,
            String backendAddress) {
        this.stage = stage;
        stage.setOnHidden(event -> dispose());
        this.authApi = authApi;
        this.healthApi = healthApi;
        this.dashboardApi = dashboardApi;
        this.onboardingApi = onboardingApi;
        this.courseJobApi = courseJobApi;
        this.practiceApi = practiceApi;
        this.progressApi = progressApi;
        this.profileApi = profileApi;
        this.adminApi = adminApi;
        this.executor = executor;
        this.backendAddress = backendAddress;
    }

    public void showLogin(String message) {
        authApi.clearAuthentication();
        show(
                "login-view.fxml",
                new LoginController(authApi, courseJobApi, this, executor, message));
    }

    public void showRegistration() {
        authApi.clearAuthentication();
        show("register-view.fxml", new RegisterController(authApi, this, executor));
    }

    // Choose the staff or candidate starting screen from the account response.
    public void showAccount(AccountSummary accountSummary) {
        if (accountSummary.isAdministrator()) {
            show(
                    "admin-view.fxml",
                    new AdminController(accountSummary, adminApi, authApi, this, executor));
        } else {
            showDashboard(accountSummary, true);
        }
    }

    public void showDashboard(AccountSummary accountSummary) {
        showDashboard(accountSummary, false);
    }

    // When appropriate, an empty dashboard leads the candidate into onboarding.
    private void showDashboard(AccountSummary accountSummary, boolean onboardingWhenEmpty) {
        show(
                "dashboard-view.fxml",
                new DashboardController(
                        accountSummary,
                        authApi,
                        dashboardApi,
                        this,
                        executor,
                        onboardingWhenEmpty));
    }

    public void showOnboarding(AccountSummary accountSummary) {
        show(
                "onboarding-view.fxml",
                new OnboardingController(
                        accountSummary, onboardingApi, courseJobApi, this, executor));
    }

    public void showCourseJob(AccountSummary accountSummary, CourseJobStatus courseJobStatus) {
        show(
                "course-waiting-view.fxml",
                new CourseWaitingController(
                        accountSummary, courseJobApi, this, executor, courseJobStatus));
    }

    public void showPractice(
            AccountSummary accountSummary, int courseId, Integer chapterId, boolean review) {
        show(
                "practice-view.fxml",
                new PracticeController(
                        accountSummary, practiceApi, this, executor, courseId, chapterId, review));
    }

    public void showProgress(AccountSummary accountSummary) {
        show(
                "progress-view.fxml",
                new ProgressController(accountSummary, progressApi, this, executor));
    }

    public void showProfile(AccountSummary accountSummary) {
        show(
                "profile-view.fxml",
                new ProfileController(accountSummary, profileApi, this, executor));
    }

    // Display connection status for the currently configured backend.
    public void showConnection() {
        authApi.clearAuthentication();
        show(
                "connection-view.fxml",
                new ConnectionController(healthApi, executor, backendAddress, () -> showLogin("")));
    }

    public void dispose() {
        authApi.clearAuthentication();
        disposeScreen();
    }

    // Mark the previous controller inactive before opening another screen.
    private void disposeScreen() {
        if (currentScreenController != null) {
            currentScreenController.dispose();
        }
    }

    // Connect the controller to its FXML and initialize the scene.
    private void show(String view, ScreenController screenController) {
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/" + view));
        loader.setControllerFactory(controllerType -> screenController);
        try {
            Parent root = loader.load();
            disposeScreen();
            currentScreenController = screenController;
            if (stage.getScene() == null) {
                stage.setScene(new Scene(root));
            } else {
                stage.getScene().setRoot(root);
            }
        } catch (IOException error) {
            screenController.dispose();
            throw new UncheckedIOException("Could not open " + view, error);
        }
    }
}
