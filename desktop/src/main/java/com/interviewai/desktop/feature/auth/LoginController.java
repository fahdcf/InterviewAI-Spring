package com.interviewai.desktop.feature.auth;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.AuthApi;
import com.interviewai.desktop.api.CourseJobApi;
import com.interviewai.desktop.api.dto.CourseJobStatus;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.concurrent.Executor;

// Shows sign-in and chooses the first screen for the account.
public class LoginController extends ScreenController {

    private final AuthApi authApi;
    private final CourseJobApi courseJobApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;
    // The navigator can pass a reason for returning to sign-in.
    private final String initialMessage;

    @FXML private VBox form;
    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Label statusLabel;

    public LoginController(
            AuthApi authApi,
            CourseJobApi courseJobApi,
            DesktopNavigator desktopNavigator,
            Executor executor,
            String initialMessage) {
        this.authApi = authApi;
        this.courseJobApi = courseJobApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
        this.initialMessage = initialMessage;
    }

    @FXML
    private void initialize() {
        statusLabel.setText(initialMessage);
    }

    // Sign in in the background, then check for a pending generation job for candidates.
    @FXML
    private void onLogin() {
        String identifier = usernameField.getText().strip();
        String password = passwordField.getText();
        if (identifier.isBlank() || password.isBlank()) {
            statusLabel.setText("Enter your username or email and password.");
            return;
        }

        form.setDisable(true);
        passwordField.clear();
        statusLabel.setText("Signing in…");
        Task<LoginResult> loginTask =
                new Task<>() {
                    @Override
                    protected LoginResult call() throws Exception {
                        AccountSummary accountSummary = authApi.login(identifier, password);
                        CourseJobStatus courseJobStatus =
                                accountSummary.isAdministrator() ? null : courseJobApi.latest();
                        return new LoginResult(accountSummary, courseJobStatus);
                    }
                };
        loginTask.setOnSucceeded(
                event -> {
                    LoginResult loginResult = loginTask.getValue();
                    CourseJobStatus courseJobStatus = loginResult.job();
                    if (courseJobStatus != null
                            && !"SUCCEEDED".equals(courseJobStatus.getStatus())) {
                        desktopNavigator.showCourseJob(loginResult.account(), courseJobStatus);
                    } else {
                        desktopNavigator.showAccount(loginResult.account());
                    }
                });
        loginTask.setOnFailed(
                event -> {
                    authApi.clearAuthentication();
                    form.setDisable(false);
                    if (loginTask.getException() instanceof ApiException error) {
                        statusLabel.setText(error.getMessage());
                    } else {
                        statusLabel.setText(
                                "Could not sign in. Check the connection and try again.");
                    }
                });
        submit(loginTask, executor);
    }

    // Keeps the account and any pending job together until navigation runs.
    private record LoginResult(AccountSummary account, CourseJobStatus job) {}

    @FXML
    private void onOpenCreateAccount() {
        desktopNavigator.showRegistration();
    }

    @FXML
    private void onForgotPassword() {
        statusLabel.setText("Password reset is unavailable. Ask an administrator for help.");
    }

    // The connection screen can diagnose an unavailable backend before sign-in.
    @FXML
    private void onCheckConnection() {
        desktopNavigator.showConnection();
    }
}
