package com.interviewai.desktop.feature.onboarding;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.CourseJobApi;
import com.interviewai.desktop.api.OnboardingApi;
import com.interviewai.desktop.api.dto.OnboardingPreferences;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;

import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

// Loads the candidate's interview settings and starts course generation.
public class OnboardingController extends ScreenController {

    private final AccountSummary accountSummary;
    private final OnboardingApi onboardingApi;
    private final CourseJobApi courseJobApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;

    @FXML private VBox form;
    @FXML private ComboBox<String> interviewType;
    @FXML private ComboBox<String> language;
    @FXML private ComboBox<String> timeline;
    @FXML private TextField context;
    @FXML private TextArea description;
    @FXML private CheckBox removeCv;
    @FXML private Label cvStatus;
    @FXML private Label statusLabel;

    private Path cv;
    // Keep the same request ID across retries from this screen.
    private UUID generationRequest;

    public OnboardingController(
            AccountSummary accountSummary,
            OnboardingApi onboardingApi,
            CourseJobApi courseJobApi,
            DesktopNavigator desktopNavigator,
            Executor executor) {
        this.accountSummary = accountSummary;
        this.onboardingApi = onboardingApi;
        this.courseJobApi = courseJobApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
    }

    // Restore saved preferences when the onboarding form opens.
    @FXML
    private void initialize() {
        configureOptions(interviewType, "JOB", "VISA", "INTERNSHIP", "UNIVERSITY");
        configureOptions(language, "ENGLISH", "FRENCH", "ARABIC", "SPANISH");
        configureOptions(timeline, "TOMORROW", "THIS_WEEK", "LATER");
        run(
                "Loading preferences…",
                onboardingApi::load,
                onboardingPreferences -> {
                    if (onboardingPreferences != null) {
                        interviewType.setValue(onboardingPreferences.getInterviewType());
                        language.setValue(onboardingPreferences.getLanguage());
                        timeline.setValue(onboardingPreferences.getTimeline());
                        context.setText(onboardingPreferences.getContext());
                        description.setText(onboardingPreferences.getDescription());
                    }
                    showSavedCv(onboardingPreferences != null && onboardingPreferences.isHasCv());
                    statusLabel.setText("");
                });
    }

    private void configureOptions(ComboBox<String> picker, String... options) {
        picker.getItems().setAll(options);
        picker.setConverter(
                new StringConverter<>() {
                    @Override
                    public String toString(String value) {
                        if (value == null) {
                            return "";
                        }
                        String lower = value.toLowerCase(Locale.ROOT).replace('_', ' ');
                        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
                    }

                    @Override
                    public String fromString(String label) {
                        throw new UnsupportedOperationException("Choose a listed option.");
                    }
                });
        picker.getSelectionModel().selectFirst();
    }

    // Pick an optional file while keeping the existing CV until saving succeeds.
    @FXML
    private void chooseCv() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose your CV");
        chooser.getExtensionFilters()
                .add(
                        new FileChooser.ExtensionFilter(
                                "Documents (PDF, DOCX, DOC)", "*.pdf", "*.docx", "*.doc"));
        File chosen = chooser.showOpenDialog(form.getScene().getWindow());
        if (chosen != null) {
            cv = chosen.toPath();
            removeCv.setSelected(false);
            cvStatus.setText(chosen.getName() + " selected");
        }
    }

    @FXML
    private void save() {
        savePreferences(false);
    }

    @FXML
    private void generate() {
        savePreferences(true);
    }

    private void savePreferences(boolean generate) {
        if (context.getText().isBlank()) {
            statusLabel.setText("Enter the role, programme, or other context for the interview.");
            return;
        }
        OnboardingPreferences onboardingPreferences = new OnboardingPreferences();
        onboardingPreferences.setInterviewType(interviewType.getValue());
        onboardingPreferences.setLanguage(language.getValue());
        onboardingPreferences.setTimeline(timeline.getValue());
        onboardingPreferences.setContext(context.getText().strip());
        onboardingPreferences.setDescription(description.getText());
        onboardingPreferences.setRemoveCv(removeCv.isSelected());
        Path file = onboardingPreferences.isRemoveCv() ? null : cv;

        if (generate) {
            if (generationRequest == null) {
                generationRequest = UUID.randomUUID();
            }
            UUID request = generationRequest;
            run(
                    "Starting course generation…",
                    () -> {
                        // Save preferences first because the job snapshots the stored values.
                        onboardingApi.save(onboardingPreferences, file);
                        return courseJobApi.start(request);
                    },
                    courseJobStatus ->
                            desktopNavigator.showCourseJob(accountSummary, courseJobStatus));
            return;
        }
        run(
                "Saving preferences…",
                () -> onboardingApi.save(onboardingPreferences, file),
                savedOnboardingPreferences -> {
                    cv = null;
                    showSavedCv(savedOnboardingPreferences.isHasCv());
                    statusLabel.setText("Your preferences are saved.");
                });
    }

    @FXML
    private void back() {
        desktopNavigator.showDashboard(accountSummary);
    }

    // Reflect the backend's saved CV state without exposing extracted text.
    private void showSavedCv(boolean hasCv) {
        removeCv.setSelected(false);
        removeCv.setVisible(hasCv);
        removeCv.setManaged(hasCv);
        cvStatus.setText(hasCv ? "CV text is saved." : "No CV selected.");
    }

    private <T> void run(String message, Callable<T> action, Consumer<T> success) {
        form.setDisable(true);
        statusLabel.setText(message);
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
                    statusLabel.setText(
                            task.getException() instanceof ApiException error
                                    ? error.getMessage()
                                    : "Could not complete the request. Check your connection and file.");
                });
        submit(task, executor);
    }
}
