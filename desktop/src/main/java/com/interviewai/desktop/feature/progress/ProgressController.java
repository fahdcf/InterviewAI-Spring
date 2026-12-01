package com.interviewai.desktop.feature.progress;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.ProgressApi;
import com.interviewai.desktop.api.ProgressApi.Goal;
import com.interviewai.desktop.api.ProgressApi.Page;
import com.interviewai.desktop.api.ProgressApi.Quest;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

// Shows practice totals, goals, rankings, and quest rewards.
public class ProgressController extends ScreenController {

    private final AccountSummary accountSummary;
    private final ProgressApi progressApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;
    // Track reward requests separately for daily and monthly quests.
    private final Map<String, UUID> requestIds = new HashMap<>();
    private final Timeline countdown =
            new Timeline(new KeyFrame(Duration.seconds(1), event -> updateCountdowns()));
    private List<Quest> quests = List.of();

    @FXML private VBox content;
    @FXML private Label summaryLabel;
    @FXML private Label statusLabel;
    @FXML private BarChart<String, Number> xpChart;
    @FXML private ListView<Goal> goals;
    @FXML private ListView<String> rankings;
    @FXML private TextField goalName;
    @FXML private TextField goalTarget;
    @FXML private ComboBox<String> goalType;
    @FXML private Label dailyLabel;
    @FXML private Label monthlyLabel;
    @FXML private Button dailyClaim;
    @FXML private Button monthlyClaim;

    public ProgressController(
            AccountSummary accountSummary,
            ProgressApi progressApi,
            DesktopNavigator desktopNavigator,
            Executor executor) {
        this.accountSummary = accountSummary;
        this.progressApi = progressApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
    }

    // Connect the goal inputs and start the quest countdown.
    @FXML
    private void initialize() {
        goalType.getItems().setAll("QUESTIONS", "XP", "CHAPTERS", "TIME", "COURSES", "STREAK");
        goalType.getSelectionModel().selectFirst();
        goals.setCellFactory(
                list ->
                        new ListCell<>() {
                            @Override
                            protected void updateItem(Goal goal, boolean empty) {
                                super.updateItem(goal, empty);
                                setText(
                                        empty || goal == null
                                                ? null
                                                : goal.name()
                                                        + "  ·  "
                                                        + goal.type()
                                                        + "  ·  "
                                                        + goal.currentValue()
                                                        + " / "
                                                        + goal.target());
                            }
                        });
        goals.getSelectionModel()
                .selectedItemProperty()
                .addListener(
                        (observable, previousGoal, selectedGoal) -> {
                            if (selectedGoal != null) {
                                goalName.setText(selectedGoal.name());
                                goalType.setValue(selectedGoal.type());
                                goalTarget.setText(Integer.toString(selectedGoal.target()));
                            }
                        });
        countdown.setCycleCount(Timeline.INDEFINITE);
        content.sceneProperty()
                .addListener(
                        (observable, previous, current) -> {
                            if (current == null) {
                                countdown.stop();
                            } else {
                                countdown.play();
                            }
                        });
        refresh();
    }

    @FXML
    private void refresh() {
        run("Loading progress…", progressApi::load, this::render);
    }

    @FXML
    private void addGoal() {
        saveGoal(null);
    }

    @FXML
    private void updateGoal() {
        Goal selectedGoal = goals.getSelectionModel().getSelectedItem();
        if (selectedGoal == null) {
            statusLabel.setText("Select a goal to update.");
            return;
        }
        saveGoal(selectedGoal);
    }

    // The selected goal determines whether the request adds or edits a goal.
    private void saveGoal(Goal selectedGoal) {
        String name = goalName.getText().strip();
        String type = goalType.getValue();
        int target;
        try {
            target = Integer.parseInt(goalTarget.getText().strip());
        } catch (NumberFormatException invalid) {
            statusLabel.setText("Enter a whole number as the goal target.");
            return;
        }
        if (name.isEmpty() || target < 1) {
            statusLabel.setText("Enter a goal name and a target greater than zero.");
            return;
        }
        run(
                "Saving goal…",
                () -> {
                    if (selectedGoal == null) {
                        progressApi.addGoal(name, type, target);
                    } else {
                        progressApi.updateGoal(selectedGoal.id(), name, type, target);
                    }
                    return null;
                },
                result -> {
                    goals.getSelectionModel().clearSelection();
                    goalName.clear();
                    goalTarget.clear();
                    refresh();
                });
    }

    @FXML
    private void removeGoal() {
        Goal goal = goals.getSelectionModel().getSelectedItem();
        if (goal == null) {
            statusLabel.setText("Select a goal to remove.");
            return;
        }
        run(
                "Removing goal…",
                () -> {
                    progressApi.removeGoal(goal.id());
                    return null;
                },
                result -> refresh());
    }

    @FXML
    private void claimDaily() {
        claim("daily");
    }

    @FXML
    private void claimMonthly() {
        claim("monthly");
    }

    // Reuse the request ID while a reward operation can still be retried.
    private void claim(String type) {
        UUID id = requestIds.computeIfAbsent(type, key -> UUID.randomUUID());
        run(
                "Claiming reward…",
                () -> {
                    progressApi.claim(type, id);
                    return null;
                },
                result -> {
                    requestIds.remove(type);
                    refresh();
                });
    }

    // Stop the local timer when leaving the progress screen.
    @Override
    public void dispose() {
        super.dispose();
        countdown.stop();
    }

    @FXML
    private void back() {
        desktopNavigator.showDashboard(accountSummary);
    }

    // Update summary, XP chart, leaderboard, and quests together from one load.
    private void render(Page progressPage) {
        ProgressApi.Summary progressSummary = progressPage.summary();
        String accuracy =
                progressSummary.answered() == 0
                        ? "—"
                        : Math.round(progressSummary.correct() * 100.0 / progressSummary.answered())
                                + "%";
        summaryLabel.setText(
                String.format(
                        "%,d XP  ·  %d day streak  ·  %s accuracy%n"
                                + "%d chapters completed  ·  %d courses  ·  %d estimated minutes",
                        progressSummary.totalXp(),
                        progressSummary.streak(),
                        accuracy,
                        progressSummary.completedChapters(),
                        progressSummary.totalCourses(),
                        progressSummary.estimatedMinutes()));

        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (ProgressApi.DailyXp dailyXp : progressSummary.recentXp()) {
            series.getData().add(new XYChart.Data<>(dailyXp.date().substring(5), dailyXp.xp()));
        }
        xpChart.getData().clear();
        xpChart.getData().add(series);
        goals.getItems().setAll(progressPage.goals());
        rankings.getItems().clear();
        for (ProgressApi.Ranking ranking : progressPage.leaderboard()) {
            rankings.getItems()
                    .add(String.format("%s  ·  %,d XP", ranking.username(), ranking.xp()));
        }
        quests = progressPage.quests();
        updateCountdowns();
        statusLabel.setText("");
    }

    // Refresh time labels locally between backend responses.
    private void updateCountdowns() {
        for (Quest quest : quests) {
            if ("daily".equals(quest.type())) {
                showQuest(quest, dailyLabel, dailyClaim);
            } else {
                showQuest(quest, monthlyLabel, monthlyClaim);
            }
        }
    }

    private void showQuest(Quest quest, Label label, Button button) {
        Instant endsAt = OffsetDateTime.parse(quest.resetsAt()).toInstant();
        long remaining = Math.max(0, java.time.Duration.between(Instant.now(), endsAt).toSeconds());
        String reset =
                remaining == 0
                        ? "Refresh to load the new quest"
                        : String.format(
                                "Resets in %dd %02d:%02d:%02d",
                                remaining / 86_400,
                                remaining / 3_600 % 24,
                                remaining / 60 % 60,
                                remaining % 60);
        label.setText(
                String.format(
                        "%d / %d  ·  %,d XP%s%n%s",
                        quest.current(),
                        quest.target(),
                        quest.reward(),
                        quest.claimed() ? "  ·  Claimed" : "",
                        reset));
        button.setDisable(!quest.available() || remaining == 0);
    }

    private <T> void run(String message, Callable<T> work, Consumer<T> success) {
        content.setDisable(true);
        statusLabel.setText(message);
        Task<T> task =
                new Task<>() {
                    @Override
                    protected T call() throws Exception {
                        return work.call();
                    }
                };
        task.setOnSucceeded(
                event -> {
                    content.setDisable(false);
                    success.accept(task.getValue());
                });
        task.setOnFailed(
                event -> {
                    content.setDisable(false);
                    if (task.getException() instanceof ApiException error
                            && error.getStatus() == 401) {
                        desktopNavigator.showLogin("Sign in again to continue.");
                        return;
                    }
                    statusLabel.setText(
                            task.getException() instanceof ApiException error
                                    ? error.getMessage()
                                    : "Could not load or save progress. Try again.");
                });
        submit(task, executor);
    }
}
