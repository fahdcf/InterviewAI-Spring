package com.interviewai.desktop;

import com.interviewai.desktop.api.AdminApi;
import com.interviewai.desktop.api.ApiClient;
import com.interviewai.desktop.api.AuthApi;
import com.interviewai.desktop.api.CourseJobApi;
import com.interviewai.desktop.api.DashboardApi;
import com.interviewai.desktop.api.HealthApi;
import com.interviewai.desktop.api.OnboardingApi;
import com.interviewai.desktop.api.PracticeApi;
import com.interviewai.desktop.api.ProfileApi;
import com.interviewai.desktop.api.ProgressApi;
import com.interviewai.desktop.navigation.DesktopNavigator;
import com.interviewai.desktop.navigation.ScreenController;
import javafx.concurrent.Task;
import com.sun.net.httpserver.HttpServer;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextInputControl;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Exercises JavaFX navigation and selected journeys with controlled backends.
@EnabledIfSystemProperty(named = "interviewai.ui.tests", matches = "true")
class DesktopViewsTest {

    private Stage stage;

    // Initialize JavaFX once before creating test windows.
    @BeforeAll
    static void startJavaFx() {
        Platform.startup(() -> Platform.setImplicitExit(false));
    }

    @AfterAll
    static void stopJavaFx() {
        Platform.exit();
    }

    // A completed request must not change the view after the user navigates away.
    @Test
    void disposedScreensIgnoreLateNetworkResults() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        AtomicBoolean displayed = new AtomicBoolean();
        class DelayedScreen extends ScreenController {
            void load(ExecutorService executor) {
                Task<String> task =
                        new Task<>() {
                            @Override
                            protected String call() {
                                started.countDown();
                                boolean waiting = true;
                                while (waiting) {
                                    try {
                                        release.await();
                                        waiting = false;
                                    } catch (InterruptedException ignored) {
                                        // Model a request whose remote operation has already
                                        // started.
                                    }
                                }
                                finished.countDown();
                                return "An old account's result";
                            }
                        };
                task.setOnSucceeded(event -> displayed.set(true));
                submit(task, executor);
            }
        }
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            DelayedScreen screen =
                    onFx(
                            () -> {
                                DelayedScreen controller = new DelayedScreen();
                                controller.load(executor);
                                return controller;
                            });
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                onFx(
                        () -> {
                            screen.dispose();
                            return null;
                        });
            } finally {
                release.countDown();
            }
            assertTrue(finished.await(5, TimeUnit.SECONDS));
            onFx(() -> null);
            assertTrue(!displayed.get(), "Disposed screen displayed a late result.");
        }
    }

    // Use test account responses to exercise both routing paths.
    @Test
    void candidateAndAdministratorCanOpenTheirScreens() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicBoolean resumeGeneration = new AtomicBoolean();
        AtomicBoolean missingLesson = new AtomicBoolean();
        AtomicBoolean missingLessonRequested = new AtomicBoolean();
        AtomicBoolean credentialsExpired = new AtomicBoolean();
        server.createContext(
                "/api/v1",
                exchange -> {
                    try (exchange) {
                        String request =
                                new String(
                                        exchange.getRequestBody().readAllBytes(),
                                        StandardCharsets.UTF_8);
                        String path = exchange.getRequestURI().getPath();
                        boolean publicRoute =
                                path.equals("/api/v1/health")
                                        || path.equals("/api/v1/auth/login")
                                        || path.equals("/api/v1/auth/register");
                        if (!publicRoute
                                && (credentialsExpired.get()
                                        || !"Bearer test-access-token"
                                                .equals(
                                                        exchange.getRequestHeaders()
                                                                .getFirst("Authorization")))) {
                            exchange.sendResponseHeaders(401, -1);
                            return;
                        }
                        if (path.endsWith("/auth/login") && request.contains("resume")) {
                            resumeGeneration.set(true);
                        }
                        String response =
                                resumeGeneration.get() && path.equals("/api/v1/course-jobs/latest")
                                        ? "{\"id\":9,\"status\":\"RUNNING\",\"message\":\"Generating resumed course…\",\"progress\":30}"
                                        : responseBody(path, request);
                        if (response == null) {
                            exchange.sendResponseHeaders(204, -1);
                            return;
                        }
                        int status =
                                missingLesson.get() && path.equals("/api/v1/chapters/2/questions")
                                        ? 404
                                        : 200;
                        if (status == 404) {
                            missingLessonRequested.set(true);
                            response = "{\"message\":\"The lesson is no longer available.\"}";
                        }
                        byte[] body = response.getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "application/json");
                        exchange.sendResponseHeaders(status, body.length);
                        exchange.getResponseBody().write(body);
                    }
                });
        server.start();

        URI baseUrl = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        try (HttpClient httpClient = HttpClient.newHttpClient();
                ExecutorService executor = Executors.newSingleThreadExecutor()) {
            try {
                onFx(
                        () -> {
                            ApiClient apiClient = new ApiClient(baseUrl, httpClient);
                            stage = new Stage();
                            stage.setOpacity(0);
                            DesktopNavigator desktopNavigator =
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
                                            baseUrl.toString());
                            desktopNavigator.showLogin("");
                            stage.show();
                            return null;
                        });

                press("Check backend connection");
                waitForText("#statusLabel", "Connected to the backend.");
                press("Back to sign-in");
                press("Create account");
                assertNotNull(onFx(() -> node("#emailField")));
                press("Back to sign-in");
                signIn("candidate");
                waitForText("#xpLabel", "25 XP");
                screenshot("dashboard");

                press("Open lesson");
                waitForText("#questionLabel", "Synthetic question");
                waitForText("#status", "Provider was unavailable.");
                assertTrue(
                        onFx(
                                () ->
                                        node("#choices").lookupAll(".radio-button").stream()
                                                .map(RadioButton.class::cast)
                                                .anyMatch(
                                                        option ->
                                                                option.isSelected()
                                                                        && "Two"
                                                                                .equals(
                                                                                        option
                                                                                                .getText()))));
                press("Skip");
                waitForText("#status", "Question skipped.");
                press("Back to dashboard");
                waitForText("#xpLabel", "25 XP");

                press("Open lesson");
                waitForText("#questionLabel", "Synthetic question");
                onFx(
                        () -> {
                            ((RadioButton) node("#choices").lookup(".radio-button")).fire();
                            return null;
                        });
                press("Submit answer");
                waitForText("#status", "0/100");
                press("Explain answer");
                waitForText("#additionalExplanation", "A sample explanation.");
                press("Back to dashboard");
                waitForText("#xpLabel", "25 XP");

                press("Review this course");
                waitForText("#questionLabel", "No more questions to review.");
                press("Back to dashboard");
                waitForText("#xpLabel", "25 XP");
                press("Interview preferences");
                assertNotNull(onFx(() -> node("#interviewType")));
                waitForButton("Back to dashboard");
                press("Back to dashboard");
                waitForText("#xpLabel", "25 XP");

                press("Generation status");
                waitForText("#statusLabel", "No courses are being generated.");
                press("Back to dashboard");
                waitForText("#xpLabel", "25 XP");
                press("Progress and quests");
                waitForText("#summaryLabel", "25 XP");
                assertNotNull(onFx(() -> node("#xpChart")));
                screenshot("progress");
                onFx(
                        () -> {
                            ((ScrollPane) stage.getScene().getRoot()).setVvalue(1);
                            return null;
                        });
                waitFor(
                        () ->
                                node("#rankings")
                                                .localToScene(node("#rankings").getBoundsInLocal())
                                                .getMinY()
                                        < stage.getScene().getHeight(),
                        "the leaderboard after scrolling");
                onFx(
                        () -> {
                            ((ScrollPane) stage.getScene().getRoot()).setVvalue(0);
                            return null;
                        });
                press("Back to dashboard");
                waitForText("#xpLabel", "25 XP");
                press("Profile");
                assertNotNull(onFx(() -> node("#username")));
                waitForText("#statistics", "25 XP");
                press("Back");
                waitForText("#xpLabel", "25 XP");
                press("Sign out");
                waitForText("#statusLabel", "You signed out.");

                signIn("administrator");
                waitForText("#welcome", "Administration");
                waitForText("#overview", "3 users");
                assertNotNull(onFx(() -> node("#tabs")));
                screenshot("admin");
                press("Sign out");
                waitForText("#statusLabel", "You signed out.");
                signIn("resume");
                waitForText("#statusLabel", "Generating resumed course");
                press("Back to dashboard");
                waitForText("#xpLabel", "25 XP");
                missingLesson.set(true);
                press("Open lesson");
                waitFor(missingLessonRequested::get, "the unavailable lesson response");
                waitForText("#xpLabel", "25 XP");
                credentialsExpired.set(true);
                press("Progress and quests");
                waitForText("#statusLabel", "Sign in again to continue.");
            } finally {
                onFx(
                        () -> {
                            if (stage != null) {
                                stage.close();
                            }
                            return null;
                        });
            }
        } finally {
            server.stop(0);
        }
    }

    // Reopening the application should restore the candidate's saved progress.
    @Test
    @EnabledIfSystemProperty(named = "interviewai.restart.journey", matches = "true")
    void savedCandidateProgressSurvivesApplicationRestarts() throws Exception {
        String candidate = System.getenv("INTERVIEWAI_RESTART_CANDIDATE");
        assertNotNull(candidate);
        DesktopApplication desktopApplication = openApplication();
        try {
            signIn(candidate);
            waitForText("#xpLabel", String.format("%,d XP", 1290));
            waitForText("#chapterName", "Chapter 1");
            press("Review this chapter");
            waitForText("#questionLabel", "No more questions to review.");
            press("Back to dashboard");
            waitForText("#xpLabel", String.format("%,d XP", 1290));
            press("Progress and quests");
            waitForText("#summaryLabel", "1 chapters completed");
            waitFor(
                    () ->
                            ((ListView<?>) node("#goals"))
                                    .getItems().stream()
                                            .anyMatch(
                                                    goal ->
                                                            goal.toString()
                                                                    .contains("Practice weekly")),
                    "the saved goal");
        } finally {
            onFx(
                    () -> {
                        stage.close();
                        desktopApplication.stop();
                        return null;
                    });
        }
    }

    private DesktopApplication openApplication() throws Exception {
        return onFx(
                () -> {
                    DesktopApplication desktopApplication = new DesktopApplication();
                    stage = new Stage();
                    stage.setOpacity(0);
                    desktopApplication.start(stage);
                    return desktopApplication;
                });
    }

    // Exercise the real desktop flow against the packaged server when enabled.
    @Test
    @EnabledIfSystemProperty(named = "interviewai.journey", matches = "true")
    void desktopJourneyAgainstPackagedBackend() throws Exception {
        assertNotNull(System.getenv("INTERVIEWAI_API_URL"), "Set the disposable backend's origin.");
        DesktopApplication desktopApplication = openApplication();
        try {
            String username = "desktop-" + UUID.randomUUID().toString().substring(0, 12);
            press("Create account");
            fill("#usernameField", username);
            fill("#passwordField", "synthetic-password");
            press("Create account");
            waitForText("#statusLabel", "Account created");
            signIn(username);
            waitForButton("Generate courses");
            fill("#context", "Software developer");
            press("Generate courses");
            waitFor(
                    () ->
                            node("#coursePicker") instanceof ComboBox<?> picker
                                    && picker.getItems().size() == 2,
                    "both generated courses");

            press("Open lesson");
            for (int number = 1; number <= 40; number++) {
                waitForText("#questionLabel", number + " / 40   Question " + number + "?");
                if (number <= 20) {
                    chooseAnswer(number == 1 ? "Second" : "Example");
                } else {
                    fill("#answer", "mostly correct");
                }
                press("Submit answer");
                waitForText("#status", number == 1 ? "0/100" : "+10 XP");
                press("Next");
            }
            waitForText("#questionLabel", "No more questions in this lesson.");
            press("Back to dashboard");
            waitForText("#xpLabel", "390 XP");
            press("Review this chapter");
            waitForText("#questionLabel", "1 / 1   Question 1?");
            chooseAnswer("Example");
            press("Submit answer");
            waitForText("#status", "100/100");
            press("Explain answer");
            waitForText("#additionalExplanation", "Sample explanation.");
            press("Back to dashboard");
            waitForText("#xpLabel", "390 XP");

            press("Progress and quests");
            waitForText("#summaryLabel", "1 chapters completed");
            waitForButton("Claim daily reward");
            press("Claim daily reward");
            String rewardedXp = String.format("%,d XP", 1290);
            waitForText("#summaryLabel", rewardedXp);
            assertTrue(onFx(() -> button("Claim daily reward").isDisabled()));

            fill("#goalName", "Practice daily");
            fill("#goalTarget", "10");
            press("Add goal");
            waitFor(() -> ((ListView<?>) node("#goals")).getItems().size() == 1, "saved goal");
            onFx(
                    () -> {
                        ((ListView<?>) node("#goals")).getSelectionModel().selectFirst();
                        return null;
                    });
            fill("#goalName", "Practice weekly");
            press("Update selected");
            waitFor(
                    () ->
                            ((ListView<?>) node("#goals"))
                                    .getItems()
                                    .getFirst()
                                    .toString()
                                    .contains("Practice weekly"),
                    "updated goal");

            press("Back to dashboard");
            waitForText("#xpLabel", rewardedXp);
            press("Sign out");
            waitForText("#statusLabel", "You signed out.");
            signIn(username);
            waitForText("#xpLabel", rewardedXp);
            waitForText("#chapterName", "Chapter 1");
            press("Review this chapter");
            waitForText("#questionLabel", "No more questions to review.");
            press("Back to dashboard");
            waitForText("#xpLabel", rewardedXp);
            press("Sign out");
            waitForText("#statusLabel", "You signed out.");

            String admin = System.getenv("INTERVIEWAI_TEST_ADMIN");
            if (admin != null) {
                verifyAdminJourney(admin, username);
            }
        } finally {
            onFx(
                    () -> {
                        stage.close();
                        desktopApplication.stop();
                        return null;
                    });
        }
    }

    // Check the staff screens and their actions as a separate signed-in user.
    private void verifyAdminJourney(String admin, String candidate) throws Exception {
        signIn(admin);
        waitForText("#welcome", "Administration");
        waitForText("#overview", "Sign-ups");

        selectAdminTab("Users");
        searchAdmin("#userSearch", candidate);
        waitForText("#status", "1 users matching");
        selectFirstItem("#users");
        waitForText("#userDetails", candidate + " · Active");
        fill("#userEmail", candidate + "@example.com");
        press("Save");
        waitForText("#status", "1 users matching");
        selectFirstItem("#users");
        waitFor(
                () ->
                        ((TextInputControl) node("#userEmail"))
                                .getText()
                                .equals(candidate + "@example.com"),
                "saved candidate email");

        confirm("Suspend / activate");
        waitForText("#status", "1 users matching");
        selectFirstItem("#users");
        waitForText("#userDetails", candidate + " · Suspended");
        confirm("Suspend / activate");
        waitForText("#status", "1 users matching");
        selectFirstItem("#users");
        waitForText("#userDetails", candidate + " · Active");

        confirm("Reset XP");
        waitForText("#status", "1 users matching");
        selectFirstItem("#users");
        waitForText("#userDetails", "0 XP · 2 courses");

        selectAdminTab("Courses");
        searchAdmin("#courseSearch", candidate);
        waitForText("#status", "2 courses matching");
        selectFirstItem("#courses");
        waitForText("#courseDetails", "Status: ACTIVE");
        press("Archive / restore");
        waitForText("#status", "2 courses matching");
        selectFirstItem("#courses");
        waitForText("#courseDetails", "Status: ARCHIVED");
        press("Archive / restore");
        waitForText("#status", "2 courses matching");
        selectFirstItem("#courses");
        waitForText("#courseDetails", "Status: ACTIVE");
        confirm("Delete course");
        waitForText("#status", "1 courses matching");

        selectAdminTab("Users");
        waitForText("#status", "1 users matching");
        selectFirstItem("#users");
        confirm("Reset progress");
        waitForText("#status", "1 users matching");
        press("Sign out");
        waitForText("#statusLabel", "You signed out.");
        signIn(candidate);
        waitForText("#xpLabel", "0 XP");
        waitForText("#courseProgress", "0 of 12 chapters completed");
        waitFor(
                () -> ((ComboBox<?>) node("#coursePicker")).getItems().size() == 1,
                "one remaining course");
    }

    private void selectAdminTab(String name) throws Exception {
        onFx(
                () -> {
                    TabPane tabs = (TabPane) node("#tabs");
                    tabs.getTabs().stream()
                            .filter(tab -> name.equals(tab.getText()))
                            .findFirst()
                            .ifPresent(tabs.getSelectionModel()::select);
                    return null;
                });
    }

    private void searchAdmin(String selector, String search) throws Exception {
        waitFor(() -> node(selector) != null && !node(selector).isDisabled(), selector);
        fill(selector, search);
        onFx(
                () -> {
                    node(selector).fireEvent(new ActionEvent());
                    return null;
                });
    }

    private void selectFirstItem(String selector) throws Exception {
        onFx(
                () -> {
                    ((ListView<?>) node(selector)).getSelectionModel().selectFirst();
                    return null;
                });
    }

    private void confirm(String action) throws Exception {
        onFx(
                () -> {
                    Platform.runLater(
                            () ->
                                    Window.getWindows().stream()
                                            .filter(
                                                    window ->
                                                            window.isShowing()
                                                                    && window.getScene().getRoot()
                                                                            instanceof DialogPane)
                                            .map(window -> (DialogPane) window.getScene().getRoot())
                                            .findFirst()
                                            .ifPresent(
                                                    dialog ->
                                                            ((Button)
                                                                            dialog.lookupButton(
                                                                                    ButtonType.OK))
                                                                    .fire()));
                    button(action).fire();
                    return null;
                });
    }

    // Capture the chosen view only when the test requests an image.
    private void screenshot(String name) throws Exception {
        String folder = System.getProperty("interviewai.screenshots");
        if (folder == null) {
            return;
        }
        onFx(
                () -> {
                    stage.setWidth(1100);
                    stage.setHeight(800);
                    return null;
                });
        Thread.sleep(150);
        onFx(
                () -> {
                    stage.getScene().getRoot().applyCss();
                    stage.getScene().getRoot().layout();
                    var snapshot = stage.getScene().getRoot().snapshot(null, null);
                    BufferedImage image =
                            new BufferedImage(
                                    (int) snapshot.getWidth(),
                                    (int) snapshot.getHeight(),
                                    BufferedImage.TYPE_INT_ARGB);
                    for (int y = 0; y < image.getHeight(); y++) {
                        for (int x = 0; x < image.getWidth(); x++) {
                            image.setRGB(x, y, snapshot.getPixelReader().getArgb(x, y));
                        }
                    }
                    Files.createDirectories(Path.of(folder));
                    ImageIO.write(image, "png", Path.of(folder, name + ".png").toFile());
                    return null;
                });
    }

    private void chooseAnswer(String answer) throws Exception {
        onFx(
                () -> {
                    RadioButton option =
                            node("#choices").lookupAll(".radio-button").stream()
                                    .map(RadioButton.class::cast)
                                    .filter(button -> answer.equals(button.getText()))
                                    .findFirst()
                                    .orElseThrow(
                                            () ->
                                                    new AssertionError(
                                                            "Choice not found: " + answer));
                    option.fire();
                    return null;
                });
    }

    private void fill(String selector, String value) throws Exception {
        onFx(
                () -> {
                    ((TextInputControl) node(selector)).setText(value);
                    return null;
                });
    }

    private static String responseBody(String path, String request) throws IOException {
        return switch (path) {
            case "/api/v1/health" -> "{\"status\":\"UP\"}";
            case "/api/v1/auth/login" ->
                    """
                    {"accessToken":"test-access-token","tokenType":"Bearer","expiresAt":"2099-01-01T00:00:00Z","account":%s}
                    """
                            .formatted(
                                    request.contains("administrator")
                                            ? """
                      {"id":2,"username":"Administrator","administrator":true,"roles":["SUPER_ADMIN"],"permissions":[]}
                      """
                                            : """
                      {"id":1,"username":"Candidate","administrator":false,"roles":["CANDIDATE"],"permissions":[]}
                      """);
            case "/api/v1/me/onboarding", "/api/v1/course-jobs/latest", "/api/v1/me/navigation" ->
                    null;
            case "/api/v1/dashboard" ->
                    """
                    {"courses":[{"id":1,"title":"Synthetic course","status":"ACTIVE"}],"pairs":[],
                     "activeCourseId":1,"activeChapterId":2,"chapters":[{"id":2,"number":1,"name":"First chapter",
                     "description":"Chapter description","status":"NOT_STARTED","questionCount":1,"answeredCount":0}],
                     "totalXp":25,"streak":1}
                    """;
            case "/api/v1/chapters/2/questions" ->
                    """
                    [{"id":1,"chapterId":2,"text":"Synthetic question","type":"MULTIPLE_CHOICE",
                      "status":"NOT_STARTED","choices":["One","Two"],
                      "savedAttempt":{"id":7,"status":"FAILED","mode":"LESSON","answer":"Two",
                        "explanation":"Provider was unavailable.","xpAwarded":0}}]
                    """;
            case "/api/v1/course-jobs/9" ->
                    """
                    {"id":9,"status":"RUNNING","message":"Generating resumed course…","progress":30}
                    """;
            case "/api/v1/questions/1/attempts" ->
                    """
                    {"id":1,"status":"GRADED","score":0,"explanation":"Expected answer: One","xpAwarded":0}
                    """;
            case "/api/v1/questions/1/explanations" ->
                    """
                    {"explanation":"A sample explanation."}
                    """;
            case "/api/v1/courses/1/review",
                    "/api/v1/goals",
                    "/api/v1/quests",
                    "/api/v1/leaderboard" ->
                    "[]";
            case "/api/v1/progress" ->
                    """
                    {"totalXp":25,"streak":1,"answered":1,"correct":1,"completedChapters":0,"totalCourses":1,
                     "estimatedMinutes":17,"recentXp":[{"date":"2026-11-16","xp":25}]}
                    """;
            case "/api/v1/admin/overview" ->
                    """
                    {"users":3,"activeUsers":2,"dailySignups":1,"weeklySignups":2,"monthlySignups":3,
                     "courses":1,"completedCourses":0,"completedChapters":0,"questions":1,
                     "interviewTypes":{"JOB":1},"languages":{"ENGLISH":1},
                     "signupTrend":{"2026-11-16":1},"usageTrend":{"2026-11-16":1}}
                    """;
            default -> throw new IOException("Unexpected smoke fixture path: " + path);
        };
    }

    private void signIn(String username) throws Exception {
        fill("#usernameField", username);
        fill("#passwordField", "synthetic-password");
        press("Sign in");
    }

    private void press(String label) throws Exception {
        onFx(
                () -> {
                    Button button = button(label);
                    assertTrue(!button.isDisabled(), "Button disabled: " + label);
                    button.fire();
                    return null;
                });
    }

    private void waitForButton(String label) throws Exception {
        waitFor(
                () -> {
                    stage.getScene().getRoot().applyCss();
                    return stage.getScene().getRoot().lookupAll(".button").stream()
                            .anyMatch(
                                    node ->
                                            node instanceof Button button
                                                    && label.equals(button.getText())
                                                    && !button.isDisabled());
                },
                label);
    }

    private void waitForText(String selector, String text) throws Exception {
        try {
            waitFor(
                    () -> {
                        Node match = node(selector);
                        return match instanceof Label label && label.getText().contains(text);
                    },
                    text);
        } catch (AssertionError missing) {
            String actual =
                    onFx(
                            () ->
                                    node(selector) instanceof Label label
                                            ? label.getText()
                                            : "(no label)");
            throw new AssertionError(
                    missing.getMessage() + ". " + selector + " showed: " + actual, missing);
        }
    }

    private void waitFor(Callable<Boolean> condition, String expected) throws Exception {
        for (int attempt = 0; attempt < 150; attempt++) {
            if (onFx(condition)) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("The desktop did not display: " + expected);
    }

    private Button button(String text) {
        stage.getScene().getRoot().applyCss();
        return stage.getScene().getRoot().lookupAll(".button").stream()
                .filter(node -> node instanceof Button button && text.equals(button.getText()))
                .map(Button.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Button not found: " + text));
    }

    private Node node(String selector) {
        stage.getScene().getRoot().applyCss();
        return stage.getScene().lookup(selector);
    }

    // Run view reads and actions on the JavaFX application thread.
    private <T> T onFx(Callable<T> operation) throws Exception {
        FutureTask<T> task = new FutureTask<>(operation);
        Platform.runLater(task);
        return task.get(6, TimeUnit.SECONDS);
    }
}
