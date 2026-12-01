package com.interviewai.desktop.feature.practice;

import com.interviewai.desktop.api.AccountSummary;
import com.interviewai.desktop.navigation.ScreenController;
import com.interviewai.desktop.api.ApiException;
import com.interviewai.desktop.api.PracticeApi;
import com.interviewai.desktop.api.dto.AttemptResult;
import com.interviewai.desktop.api.dto.PracticeQuestion;
import com.interviewai.desktop.navigation.DesktopNavigator;
import javafx.animation.PauseTransition;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

// Runs the lesson and review flows in one JavaFX controller.
public class PracticeController extends ScreenController {

    private final AccountSummary accountSummary;
    private final PracticeApi practiceApi;
    private final DesktopNavigator desktopNavigator;
    private final Executor executor;
    private final int courseId;
    private final Integer chapterId;
    private final boolean review;
    private final PauseTransition poll = new PauseTransition(Duration.seconds(1));
    private final ToggleGroup options = new ToggleGroup();

    @FXML private Label title;
    @FXML private Label questionLabel;
    @FXML private VBox choices;
    @FXML private TextArea answer;
    @FXML private Label status;
    @FXML private Label feedback;
    @FXML private Button submitButton;
    @FXML private Button nextButton;
    @FXML private Button skipButton;
    @FXML private Button explainButton;
    @FXML private Label additionalExplanation;

    private List<PracticeQuestion> practiceQuestions = List.of();
    private int index;
    private boolean closed;
    private boolean complete;
    // Keep the ID for a submission while its request can still be retried.
    private UUID requestId;
    private String submittedAnswer;
    private boolean submittedSkip;
    private Long pendingAttempt;
    private Long gradedAttempt;

    public PracticeController(
            AccountSummary accountSummary,
            PracticeApi practiceApi,
            DesktopNavigator desktopNavigator,
            Executor executor,
            int courseId,
            Integer chapterId,
            boolean review) {
        this.accountSummary = accountSummary;
        this.practiceApi = practiceApi;
        this.desktopNavigator = desktopNavigator;
        this.executor = executor;
        this.courseId = courseId;
        this.chapterId = chapterId;
        this.review = review;
    }

    // Choose the question list for lesson, chapter review, or course review.
    @FXML
    private void initialize() {
        title.setText(review ? "Review incorrect answers" : "Lesson practice");
        poll.setOnFinished(event -> checkAttempt());
        run(
                "Loading questions…",
                () -> practiceApi.questions(courseId, chapterId, review),
                loadedPracticeQuestions -> {
                    practiceQuestions = loadedPracticeQuestions;
                    while (!review
                            && index < practiceQuestions.size()
                            && List.of("COMPLETED", "INCORRECT")
                                    .contains(practiceQuestions.get(index).status())) {
                        index++;
                    }
                    if (index == practiceQuestions.size() && !practiceQuestions.isEmpty()) {
                        index = 0;
                    }
                    showQuestion();
                });
    }

    // Capture the chosen or typed answer before sending it to the backend.
    @FXML
    private void submit() {
        if (pendingAttempt != null) {
            checkAttempt();
            return;
        }
        PracticeQuestion practiceQuestion = practiceQuestions.get(index);
        String input = answer.getText().strip();
        if (isMultipleChoice(practiceQuestion)) {
            input =
                    options.getSelectedToggle() == null
                            ? ""
                            : (String) options.getSelectedToggle().getUserData();
        }
        if (input.isBlank()) {
            status.setText("Enter or select an answer.");
            return;
        }
        sendAnswer(practiceQuestion, input, false);
    }

    // An explicit skip counts as a submission without answer text.
    @FXML
    private void skip() {
        if (review) {
            next();
        } else {
            sendAnswer(practiceQuestions.get(index), "", true);
        }
    }

    @FXML
    private void next() {
        index++;
        showQuestion();
    }

    @Override
    public void dispose() {
        super.dispose();
        closed = true;
        poll.stop();
    }

    @FXML
    private void back() {
        closed = true;
        poll.stop();
        desktopNavigator.showDashboard(accountSummary);
    }

    @FXML
    private void explain() {
        int questionId = practiceQuestions.get(index).id();
        long attemptId = gradedAttempt;
        String score = status.getText();
        run(
                "Loading explanation…",
                () -> practiceApi.explain(questionId, attemptId),
                explanation -> {
                    additionalExplanation.setText(explanation);
                    status.setText(score);
                    updateButtons(false);
                });
    }

    private void sendAnswer(PracticeQuestion practiceQuestion, String input, boolean skip) {
        if (requestId == null || !input.equals(submittedAnswer) || skip != submittedSkip) {
            requestId = UUID.randomUUID();
            submittedAnswer = input;
            submittedSkip = skip;
        }
        UUID request = requestId;
        run(
                "Submitting answer…",
                () ->
                        practiceApi.submit(
                                practiceQuestion.id(),
                                review ? "REVIEW" : "LESSON",
                                input,
                                skip,
                                request),
                this::showResult);
    }

    // Poll the attempt status while AI grading is in progress.
    private void checkAttempt() {
        long id = pendingAttempt;
        run("Waiting for feedback…", () -> practiceApi.attempt(id), this::showResult);
    }

    // Display the grade or continue polling based on the attempt state.
    private void showResult(AttemptResult attemptResult) {
        if ("QUEUED".equals(attemptResult.status()) || "RUNNING".equals(attemptResult.status())) {
            pendingAttempt = attemptResult.id();
            status.setText("Waiting for short-answer feedback…");
            poll.playFromStart();
            updateButtons(true);
            return;
        }
        pendingAttempt = null;
        if ("FAILED".equals(attemptResult.status())) {
            requestId = null;
            status.setText(attemptResult.explanation());
            updateButtons(false);
            return;
        }
        complete = true;
        gradedAttempt = submittedSkip ? null : attemptResult.id();
        status.setText(
                submittedSkip
                        ? "Question skipped."
                        : attemptResult.score()
                                + "/100"
                                + (attemptResult.xpAwarded() > 0
                                        ? "   +" + attemptResult.xpAwarded() + " XP"
                                        : ""));
        StringBuilder details = new StringBuilder();
        String explanation =
                isMultipleChoice(practiceQuestions.get(index)) || submittedSkip
                        ? attemptResult.explanation()
                        : null;
        for (String section :
                new String[] {
                    attemptResult.strengths(), attemptResult.improvements(), explanation
                }) {
            if (section != null && !section.isBlank()) {
                if (!details.isEmpty()) {
                    details.append("\n\n");
                }
                details.append(section);
            }
        }
        feedback.setText(details.toString());
        updateButtons(false);
    }

    // Restore saved work when it belongs to the current practice mode.
    private void showQuestion() {
        complete = false;
        requestId = null;
        pendingAttempt = null;
        gradedAttempt = null;
        additionalExplanation.setText("");
        answer.clear();
        feedback.setText("");
        choices.getChildren().clear();
        options.getToggles().clear();
        status.setText("");
        if (index >= practiceQuestions.size()) {
            questionLabel.setText(
                    review ? "No more questions to review." : "No more questions in this lesson.");
            setAnswerVisible(false);
            updateButtons(false);
            return;
        }
        PracticeQuestion practiceQuestion = practiceQuestions.get(index);
        questionLabel.setText(
                (index + 1) + " / " + practiceQuestions.size() + "   " + practiceQuestion.text());
        setAnswerVisible(!isMultipleChoice(practiceQuestion));
        for (String choice : practiceQuestion.choices()) {
            RadioButton option = new RadioButton(choice);
            option.getStyleClass().add("subtitle-dark");
            option.setWrapText(true);
            option.setUserData(choice);
            option.setToggleGroup(options);
            choices.getChildren().add(option);
        }
        updateButtons(false);
        AttemptResult savedAttemptResult = practiceQuestion.savedAttempt();
        String mode = review ? "REVIEW" : "LESSON";
        if (savedAttemptResult != null
                && mode.equals(savedAttemptResult.mode())
                && !"GRADED".equals(savedAttemptResult.status())) {
            submittedAnswer = savedAttemptResult.answer();
            submittedSkip = false;
            answer.setText(savedAttemptResult.answer() == null ? "" : savedAttemptResult.answer());
            for (javafx.scene.control.Toggle option : options.getToggles()) {
                if (java.util.Objects.equals(option.getUserData(), savedAttemptResult.answer())) {
                    option.setSelected(true);
                }
            }
            showResult(savedAttemptResult);
        }
    }

    private void setAnswerVisible(boolean visible) {
        answer.setVisible(visible);
        answer.setManaged(visible);
    }

    private boolean isMultipleChoice(PracticeQuestion practiceQuestion) {
        return "MULTIPLE_CHOICE".equals(practiceQuestion.type());
    }

    // Enable only the actions allowed for the current question and result.
    private void updateButtons(boolean busy) {
        boolean hasQuestion = index < practiceQuestions.size();
        boolean pending = pendingAttempt != null;
        submitButton.setDisable(busy || !hasQuestion || complete);
        submitButton.setText(pending ? "Check feedback" : "Submit answer");
        skipButton.setDisable(busy || pending || !hasQuestion || complete);
        nextButton.setDisable(busy || !complete || !hasQuestion);
        explainButton.setVisible(
                gradedAttempt != null && additionalExplanation.getText().isEmpty());
        explainButton.setManaged(explainButton.isVisible());
        explainButton.setDisable(busy);
        answer.setDisable(busy || pending || complete);
        choices.setDisable(busy || pending || complete);
    }

    private <T> void run(String message, Callable<T> action, Consumer<T> success) {
        status.setText(message);
        updateButtons(true);
        Task<T> task =
                new Task<>() {
                    @Override
                    protected T call() throws Exception {
                        return action.call();
                    }
                };
        task.setOnSucceeded(
                event -> {
                    if (!closed) {
                        success.accept(task.getValue());
                    }
                });
        task.setOnFailed(
                event -> {
                    if (closed) {
                        return;
                    }
                    if (task.getException() instanceof ApiException error
                            && error.getStatus() == 401) {
                        closed = true;
                        desktopNavigator.showLogin("Sign in again to continue.");
                        return;
                    }
                    if (task.getException() instanceof ApiException error
                            && error.getStatus() == 404) {
                        desktopNavigator.showDashboard(accountSummary);
                        return;
                    }
                    status.setText(
                            task.getException() instanceof ApiException error
                                    ? error.getMessage()
                                    : "Could not reach the backend. Try again.");
                    updateButtons(false);
                });
        submit(task, executor);
    }
}
