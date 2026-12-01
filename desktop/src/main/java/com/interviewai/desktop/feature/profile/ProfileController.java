package com.interviewai.desktop.feature.profile;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.ProfileApi;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

// Shows account details and allows profile edits or deletion.
public class ProfileController extends ScreenController {

    private AccountSummary accountSummary;
    private final ProfileApi profileApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;

    @FXML private VBox form;
    @FXML private TextField username;
    @FXML private PasswordField currentPassword;
    @FXML private PasswordField newPassword;
    @FXML private PasswordField confirmPassword;
    @FXML private Button deleteButton;
    @FXML private Label status;
    @FXML private Label statistics;

    public ProfileController(
            AccountSummary accountSummary,
            ProfileApi profileApi,
            DesktopNavigator desktopNavigator,
            Executor executor) {
        this.accountSummary = accountSummary;
        this.profileApi = profileApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
    }

    // Use the signed-in account for the form and fetch separate learning totals.
    @FXML
    private void initialize() {
        username.setText(accountSummary.getUsername());
        deleteButton.setVisible(!accountSummary.isAdministrator());
        deleteButton.setManaged(!accountSummary.isAdministrator());
        run(
                "Loading profile…",
                profileApi::progress,
                progressSummary -> {
                    statistics.setText(
                            String.format(
                                    "%,d XP · %d day streak · %d courses · %d completed chapters",
                                    progressSummary.totalXp(),
                                    progressSummary.streak(),
                                    progressSummary.totalCourses(),
                                    progressSummary.completedChapters()));
                    status.setText("");
                });
    }

    @FXML
    private void rename() {
        String name = username.getText().strip();
        if (name.isBlank()) {
            status.setText("Enter a username.");
            return;
        }
        run(
                "Saving username…",
                () -> profileApi.rename(name),
                updatedAccountSummary -> {
                    accountSummary = updatedAccountSummary;
                    username.setText(accountSummary.getUsername());
                    status.setText("Username saved.");
                });
    }

    // The form checks confirmation before sending the change.
    @FXML
    private void changePassword() {
        String oldValue = currentPassword.getText();
        String replacement = newPassword.getText();
        if (oldValue.isBlank()
                || replacement.length() < 6
                || !replacement.equals(confirmPassword.getText())) {
            status.setText(
                    "Enter your current password and matching new passwords of at least six characters.");
            return;
        }
        clearPasswords();
        run(
                "Changing password…",
                () -> {
                    profileApi.changePassword(oldValue, replacement);
                    return null;
                },
                result -> desktopNavigator.showLogin("Password changed. Sign in again."));
    }

    // Account removal requires confirmation and the current password.
    @FXML
    private void delete() {
        String password = currentPassword.getText();
        if (password.isBlank()) {
            status.setText("Enter your current password to confirm deletion.");
            return;
        }
        Alert confirm =
                new Alert(
                        Alert.AlertType.CONFIRMATION,
                        "Permanently delete your account, courses, and progress?",
                        ButtonType.CANCEL,
                        ButtonType.OK);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        clearPasswords();
        run(
                "Deleting account…",
                () -> {
                    profileApi.delete(password);
                    return null;
                },
                result -> desktopNavigator.showLogin("Your account was deleted."));
    }

    @FXML
    private void back() {
        desktopNavigator.showAccount(accountSummary);
    }

    // Clear inputs after handling a password operation.
    private void clearPasswords() {
        currentPassword.clear();
        newPassword.clear();
        confirmPassword.clear();
    }

    private <T> void run(String message, Callable<T> action, Consumer<T> success) {
        form.setDisable(true);
        status.setText(message);
        Task<T> task =
                new Task<>() {
                    @Override
                    protected T call() throws Exception {
                        return action.call();
                    }
                };
        task.setOnSucceeded(
                event -> {
                    form.setDisable(false);
                    success.accept(task.getValue());
                });
        task.setOnFailed(
                event -> {
                    form.setDisable(false);
                    if (task.getException() instanceof ApiException error
                            && error.getStatus() == 401) {
                        desktopNavigator.showLogin("Sign in again to continue.");
                        return;
                    }
                    status.setText(
                            task.getException() instanceof ApiException error
                                    ? error.getMessage()
                                    : "The backend could not save this change. Try again.");
                });
        submit(task, executor);
    }
}
