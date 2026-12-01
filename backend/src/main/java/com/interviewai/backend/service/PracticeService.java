package com.interviewai.backend.service;

import com.interviewai.backend.dto.request.AttemptRequest;
import com.interviewai.backend.dto.response.AttemptResponse;
import com.interviewai.backend.dto.response.PracticeQuestionResponse;
import com.interviewai.backend.integration.ai.OpenRouterGradingClient;
import com.interviewai.backend.integration.ai.AnswerGrade;
import com.interviewai.backend.model.entity.AnswerAttempt;
import com.interviewai.backend.model.entity.Choice;
import com.interviewai.backend.model.entity.Question;
import com.interviewai.backend.model.entity.ProgressEvent;
import com.interviewai.backend.repository.ChapterRepository;
import com.interviewai.backend.repository.ChoiceRepository;
import com.interviewai.backend.repository.CourseRepository;
import com.interviewai.backend.repository.PracticeRepository;
import com.interviewai.backend.repository.ProgressRepository;
import com.interviewai.backend.repository.QuestionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

// Handles lesson and review reads, answer submission, and feedback.
@Service
public class PracticeService {

    private static final int XP_PER_CORRECT_ANSWER = 10;
    private static final List<String> ANSWERED = List.of("COMPLETED", "INCORRECT");
    private final PracticeRepository practiceRepository;
    private final QuestionRepository questionRepository;
    private final ChapterRepository chapterRepository;
    private final ChoiceRepository choiceRepository;
    private final ProgressRepository progressRepository;
    private final CourseRepository courseRepository;
    private final AccountService accountService;
    private final OpenRouterGradingClient openRouterGradingClient;

    public PracticeService(
            PracticeRepository practiceRepository,
            CourseRepository courseRepository,
            AccountService accountService,
            OpenRouterGradingClient openRouterGradingClient,
            QuestionRepository questionRepository,
            ChapterRepository chapterRepository,
            ChoiceRepository choiceRepository,
            ProgressRepository progressRepository) {
        this.practiceRepository = practiceRepository;
        this.courseRepository = courseRepository;
        this.accountService = accountService;
        this.openRouterGradingClient = openRouterGradingClient;
        this.questionRepository = questionRepository;
        this.chapterRepository = chapterRepository;
        this.choiceRepository = choiceRepository;
        this.progressRepository = progressRepository;
    }

    // A chapter must be available even when the requested question list is empty.
    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public List<PracticeQuestionResponse> questions(int userId, int chapterId, boolean review) {
        if (!chapterRepository.ownsChapter(userId, chapterId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chapter unavailable.");
        }
        return responses(userId, questionRepository.listQuestions(userId, chapterId, review));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public List<PracticeQuestionResponse> courseReview(int userId, int courseId) {
        if (!courseRepository.existsAvailableCourse(userId, courseId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Course unavailable.");
        }
        return responses(userId, questionRepository.listCourseReview(userId, courseId));
    }

    // Grade choices locally and queue typed answers that need the provider.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public AttemptResponse submit(int userId, int questionId, AttemptRequest attemptRequest) {
        accountService.lockActiveAccount(userId);
        Question question = findQuestion(userId, questionId);
        String answer =
                attemptRequest.getAnswer() == null ? null : attemptRequest.getAnswer().strip();
        if (attemptRequest.isSkip()) {
            answer = null;
        } else if (answer == null || answer.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter or select an answer.");
        }

        String requestId = attemptRequest.getRequestId().toString();

        // Return the existing result when the client retries the same submission.
        AnswerAttempt previous =
                practiceRepository.findByUserIdAndRequestId(userId, requestId).orElse(null);
        if (previous != null) {
            if (previous.getQuestionId() != questionId
                    || !previous.getMode().equals(attemptRequest.getMode())
                    || !Objects.equals(previous.getAnswer(), answer)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "This request ID belongs to another answer.");
            }
            return toResponse(previous);
        }
        if (practiceRepository.countByUserIdAndStatusIn(userId, List.of("QUEUED", "RUNNING"))
                >= 10) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Wait for your pending answers before submitting more.");
        }
        if ("REVIEW".equals(attemptRequest.getMode())
                && !"INCORRECT".equals(question.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "This question is no longer in review.");
        }
        if (question.getCorrectAnswer() == null || question.getCorrectAnswer().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "An expected answer is missing for this question.");
        }

        boolean local = attemptRequest.isSkip() || "MULTIPLE_CHOICE".equals(question.getType());
        if (!attemptRequest.isSkip() && local && !isChoice(questionId, answer)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Choose one of the answer options.");
        }
        AnswerAttempt attempt =
                practiceRepository.save(
                        new AnswerAttempt(
                                userId,
                                questionId,
                                requestId,
                                attemptRequest.getMode(),
                                answer,
                                local ? "RUNNING" : "QUEUED"));
        if (local) {
            boolean correct =
                    answer != null && answer.equalsIgnoreCase(question.getCorrectAnswer().strip());
            String explanation =
                    question.getExplanation() == null ? "" : "\n" + question.getExplanation();
            AnswerGrade answerGrade =
                    new AnswerGrade(
                            correct ? 100 : 0,
                            null,
                            null,
                            "Expected answer: " + question.getCorrectAnswer() + explanation);
            saveGrade(attempt, question, answerGrade);
            attempt = practiceRepository.findById(attempt.getId()).orElseThrow();
        }
        return toResponse(attempt);
    }

    // The worker saves against the current question under the owner's account lock.
    @Transactional
    void completeGrading(AnswerAttempt attempt, AnswerGrade answerGrade) {
        accountService.lockActiveAccount(attempt.getUserId());
        Question current = findQuestion(attempt.getUserId(), attempt.getQuestionId());
        saveGrade(attempt, current, answerGrade);
    }

    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public AttemptResponse attempt(int userId, long id) {
        AnswerAttempt attempt =
                practiceRepository
                        .findByUserIdAndId(userId, id)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND, "Answer unavailable."));
        findQuestion(userId, attempt.getQuestionId());
        return toResponse(attempt);
    }

    Question findQuestion(int userId, int questionId) {
        return questionRepository
                .findQuestion(userId, questionId)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Question unavailable."));
    }

    // Reuse saved short-answer feedback when it already provides an explanation.
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public String explain(int userId, int questionId, long attemptId) {
        Question question = findQuestion(userId, questionId);
        AnswerAttempt attempt =
                practiceRepository
                        .findByUserIdAndId(userId, attemptId)
                        .filter(
                                saved ->
                                        saved.getQuestionId() == questionId
                                                && "GRADED".equals(saved.getStatus())
                                                && saved.getAnswer() != null)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.NOT_FOUND,
                                                "Graded answer unavailable."));
        if ("SHORT_ANSWER".equals(question.getType())
                && attempt.getExplanation() != null
                && !attempt.getExplanation().isBlank()) {
            return attempt.getExplanation();
        }
        try {
            return openRouterGradingClient.explain(
                    question.getText(), question.getCorrectAnswer(), attempt.getAnswer());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Explanation interrupted. Try again.");
        } catch (IOException unavailable) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The explanation service is unavailable. Try again.");
        }
    }

    private boolean isChoice(int questionId, String answer) {
        return choiceRepository.findByQuestionIdAndTextIsNotNullOrderByIdAsc(questionId).stream()
                .map(Choice::getText)
                .anyMatch(answer::equals);
    }

    private static AttemptResponse toResponse(AnswerAttempt attempt) {
        return new AttemptResponse(
                attempt.getId(),
                attempt.getStatus(),
                attempt.getScore(),
                attempt.getStrengths(),
                attempt.getImprovements(),
                attempt.getExplanation(),
                attempt.getXpAwarded(),
                attempt.getMode(),
                attempt.getAnswer());
    }

    // A correct lesson answer can earn XP when it completes an unfinished question.
    private void saveGrade(AnswerAttempt attempt, Question question, AnswerGrade answerGrade) {
        int chapterId = question.getChapter().getId();
        int courseId = question.getChapter().getCourse().getId();
        int xp = 0;
        if (answerGrade.passed()
                && !"COMPLETED".equals(question.getStatus())
                && "LESSON".equals(attempt.getMode())) {
            xp = XP_PER_CORRECT_ANSWER;
            progressRepository.save(new ProgressEvent(attempt.getUserId(), courseId, xp));
        }
        questionRepository.updateStatus(
                question.getId(), answerGrade.passed() ? "COMPLETED" : "INCORRECT");
        if (questionRepository.countByChapterIdAndStatusNotIn(chapterId, ANSWERED) == 0) {
            chapterRepository.completeChapter(chapterId);
        } else {
            chapterRepository.startChapter(chapterId);
        }
        courseRepository.completeIfReady(courseId);

        // A stale grading result must roll back the question update and XP together.
        if (practiceRepository.complete(
                        attempt.getId(),
                        answerGrade.score(),
                        answerGrade.strengths(),
                        answerGrade.improvements(),
                        answerGrade.explanation(),
                        xp)
                != 1) {
            throw new IllegalStateException("The answer attempt is no longer running.");
        }
    }

    // Load choices and saved attempts in batches before building question responses.
    private List<PracticeQuestionResponse> responses(int userId, List<Question> questions) {
        if (questions.isEmpty()) {
            return List.of();
        }
        int courseId = questions.getFirst().getChapter().getCourse().getId();
        Map<Integer, List<String>> choicesByQuestion = new HashMap<>();
        for (ChoiceRepository.QuestionChoice choice :
                choiceRepository.findCourseChoices(courseId)) {
            choicesByQuestion
                    .computeIfAbsent(choice.getQuestionId(), id -> new ArrayList<>())
                    .add(choice.getText());
        }
        Map<Integer, AnswerAttempt> attempts = new HashMap<>();
        for (AnswerAttempt attempt : practiceRepository.latestAttempts(userId, courseId)) {
            attempts.put(attempt.getQuestionId(), attempt);
        }
        List<PracticeQuestionResponse> practiceQuestionResponses = new ArrayList<>();
        for (Question question : questions) {
            AnswerAttempt saved = attempts.get(question.getId());
            practiceQuestionResponses.add(
                    new PracticeQuestionResponse(
                            question.getId(),
                            question.getChapter().getId(),
                            question.getText(),
                            question.getType(),
                            question.getStatus(),
                            choicesByQuestion.getOrDefault(question.getId(), List.of()),
                            saved == null ? null : toResponse(saved)));
        }
        return practiceQuestionResponses;
    }
}
