package com.interviewai.desktop.feature.dashboard;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.AuthApi;
import com.interviewai.desktop.api.DashboardApi;
import com.interviewai.desktop.api.dto.ChapterSummary;
import com.interviewai.desktop.api.dto.CoursePair;
import com.interviewai.desktop.api.dto.CourseSummary;
import com.interviewai.desktop.api.dto.DashboardResponse;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.layout.BorderPane;
import javafx.util.StringConverter;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

// Shows the selected course, chapter, and study summary.
public class DashboardController extends ScreenController {

    private final AccountSummary accountSummary;
    private final AuthApi authApi;
    private final DashboardApi dashboardApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;
    private final boolean onboardingWhenEmpty;

    @FXML private BorderPane dashboardPane;
    @FXML private Label welcomeLabel;
    @FXML private Label xpLabel;
    @FXML private Label streakLabel;
    @FXML private Label courseProgress;
    @FXML private Label chapterName;
    @FXML private Label chapterDescription;
    @FXML private Label statusLabel;
    @FXML private ComboBox<CourseSummary> coursePicker;
    @FXML private ListView<ChapterSummary> chapterList;
    @FXML private Button saveButton;
    @FXML private Button reviewChapterButton;
    @FXML private Button reviewCourseButton;

    private DashboardResponse dashboardResponse;
    private boolean rendering;

    public DashboardController(
            AccountSummary accountSummary,
            AuthApi authApi,
            DashboardApi dashboardApi,
            DesktopNavigator desktopNavigator,
            Executor executor,
            boolean onboardingWhenEmpty) {
        this.accountSummary = accountSummary;
        this.authApi = authApi;
        this.dashboardApi = dashboardApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
        this.onboardingWhenEmpty = onboardingWhenEmpty;
    }

    // Connect the course and chapter selectors before loading the first dashboard.
    @FXML
    private void initialize() {
        welcomeLabel.setText("Welcome, " + accountSummary.getUsername());
        coursePicker.setConverter(
                new StringConverter<>() {
                    @Override
                    public String toString(CourseSummary courseSummary) {
                        return courseSummary == null ? "" : courseLabel(courseSummary);
                    }

                    @Override
                    public CourseSummary fromString(String label) {
                        throw new UnsupportedOperationException("Choose an existing course.");
                    }
                });
        chapterList.setCellFactory(
                list ->
                        new ListCell<>() {
                            @Override
                            protected void updateItem(
                                    ChapterSummary chapterSummary, boolean empty) {
                                super.updateItem(chapterSummary, empty);
                                setText(
                                        empty || chapterSummary == null
                                                ? null
                                                : chapterSummary.getNumber()
                                                        + ". "
                                                        + chapterSummary.getName());
                            }
                        });
        chapterList
                .getSelectionModel()
                .selectedItemProperty()
                .addListener(
                        (observable, previousChapterSummary, chapterSummary) ->
                                showChapter(chapterSummary));
        refresh();
    }

    @FXML
    private void refresh() {
        run("Loading courses…", dashboardApi::load, this::render);
    }

    @FXML
    private void openOnboarding() {
        desktopNavigator.showOnboarding(accountSummary);
    }

    @FXML
    private void openCourseJob() {
        desktopNavigator.showCourseJob(accountSummary, null);
    }

    @FXML
    private void openProgress() {
        desktopNavigator.showProgress(accountSummary);
    }

    @FXML
    private void openProfile() {
        desktopNavigator.showProfile(accountSummary);
    }

    // Save the selected course before rendering its dashboard state.
    @FXML
    private void selectCourse() {
        CourseSummary courseSummary = coursePicker.getValue();
        if (rendering
                || dashboardResponse == null
                || courseSummary == null
                || Objects.equals(courseSummary.getId(), dashboardResponse.getActiveCourseId())) {
            return;
        }
        run(
                "Opening course…",
                () -> {
                    dashboardApi.saveLocation(courseSummary.getId(), null);
                    return dashboardApi.load();
                },
                this::render);
    }

    @FXML
    private void openLesson() {
        ChapterSummary chapterSummary = chapterList.getSelectionModel().getSelectedItem();
        if (dashboardResponse == null
                || dashboardResponse.getActiveCourseId() == null
                || chapterSummary == null) {
            return;
        }
        int courseId = dashboardResponse.getActiveCourseId();
        run(
                "Opening lesson…",
                () -> {
                    dashboardApi.saveLocation(courseId, chapterSummary.getId());
                    return null;
                },
                result ->
                        desktopNavigator.showPractice(
                                accountSummary, courseId, chapterSummary.getId(), false));
    }

    // Open a review scoped to the selected chapter.
    @FXML
    private void reviewChapter() {
        ChapterSummary chapterSummary = chapterList.getSelectionModel().getSelectedItem();
        if (dashboardResponse != null
                && dashboardResponse.getActiveCourseId() != null
                && chapterSummary != null) {
            desktopNavigator.showPractice(
                    accountSummary,
                    dashboardResponse.getActiveCourseId(),
                    chapterSummary.getId(),
                    true);
        }
    }

    // Open review across the selected course.
    @FXML
    private void reviewCourse() {
        if (dashboardResponse != null && dashboardResponse.getActiveCourseId() != null) {
            desktopNavigator.showPractice(
                    accountSummary, dashboardResponse.getActiveCourseId(), null, true);
        }
    }

    @FXML
    private void logout() {
        authApi.logout();
        desktopNavigator.showLogin("You signed out.");
    }

    // Guard against selection handlers firing while controls are repopulated.
    private void render(DashboardResponse loadedDashboardResponse) {
        if (onboardingWhenEmpty && loadedDashboardResponse.getCourses().isEmpty()) {
            desktopNavigator.showOnboarding(accountSummary);
            return;
        }
        dashboardResponse = loadedDashboardResponse;
        rendering = true;
        coursePicker.getItems().setAll(loadedDashboardResponse.getCourses());
        for (CourseSummary courseSummary : loadedDashboardResponse.getCourses()) {
            if (Objects.equals(
                    courseSummary.getId(), loadedDashboardResponse.getActiveCourseId())) {
                coursePicker.getSelectionModel().select(courseSummary);
                break;
            }
        }
        chapterList.getItems().setAll(loadedDashboardResponse.getChapters());
        for (ChapterSummary chapterSummary : loadedDashboardResponse.getChapters()) {
            if (Objects.equals(
                    chapterSummary.getId(), loadedDashboardResponse.getActiveChapterId())) {
                chapterList.getSelectionModel().select(chapterSummary);
                break;
            }
        }
        xpLabel.setText(String.format("%,d XP", loadedDashboardResponse.getTotalXp()));
        streakLabel.setText(loadedDashboardResponse.getStreak() + " day streak");
        long completed =
                loadedDashboardResponse.getChapters().stream()
                        .filter(chapterSummary -> "COMPLETED".equals(chapterSummary.getStatus()))
                        .count();
        courseProgress.setText(
                completed
                        + " of "
                        + loadedDashboardResponse.getChapters().size()
                        + " chapters completed");
        statusLabel.setText(
                loadedDashboardResponse.getCourses().isEmpty()
                        ? "Your courses will appear here after onboarding."
                        : "");
        showChapter(chapterList.getSelectionModel().getSelectedItem());
        rendering = false;
    }

    // Uses the course pair to label the technical and soft-skills tracks.
    private String courseLabel(CourseSummary courseSummary) {
        if (dashboardResponse != null) {
            for (CoursePair coursePair : dashboardResponse.getPairs()) {
                if (Objects.equals(courseSummary.getId(), coursePair.getTechnicalCourseId())) {
                    return "Technical · " + courseSummary.getTitle();
                }
                if (Objects.equals(courseSummary.getId(), coursePair.getSoftSkillsCourseId())) {
                    return "Soft skills · " + courseSummary.getTitle();
                }
            }
        }
        return courseSummary.getTitle() == null
                ? "Course " + courseSummary.getId()
                : courseSummary.getTitle();
    }

    // Update lesson details and the actions available for the selection.
    private void showChapter(ChapterSummary chapterSummary) {
        saveButton.setDisable(chapterSummary == null);
        reviewChapterButton.setDisable(chapterSummary == null);
        reviewCourseButton.setDisable(
                dashboardResponse == null || dashboardResponse.getActiveCourseId() == null);
        if (chapterSummary == null) {
            chapterName.setText("Select a chapter");
            chapterDescription.setText("");
            return;
        }
        chapterName.setText(chapterSummary.getName());
        String description =
                chapterSummary.getDescription() == null
                        ? ""
                        : chapterSummary.getDescription() + "\n\n";
        chapterDescription.setText(
                description
                        + chapterSummary.getAnsweredCount()
                        + " of "
                        + chapterSummary.getQuestionCount()
                        + " questions answered");
    }

    private <T> void run(String message, Callable<T> action, Consumer<T> onSuccess) {
        dashboardPane.setDisable(true);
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
                    dashboardPane.setDisable(false);
                    onSuccess.accept(task.getValue());
                });
        task.setOnFailed(
                event -> {
                    dashboardPane.setDisable(false);
                    if (task.getException() instanceof ApiException error
                            && error.getStatus() == 401) {
                        desktopNavigator.showLogin("Sign in again to continue.");
                        return;
                    }
                    if (dashboardResponse != null) {
                        render(dashboardResponse);
                    }
                    statusLabel.setText(
                            task.getException() instanceof ApiException error
                                    ? error.getMessage()
                                    : "Could not reach the backend. Try again.");
                });
        submit(task, executor);
    }
}
