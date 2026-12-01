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

@Service
public class PracticeService {

    private static final int XP_PER_CORRECT_ANSWER = 10;
    private static final List<String> ANSWERED = List.of("COMPLETED", "INCORRECT");
    private final PracticeRepository practice;
    private final QuestionRepository questions;
    private final ChapterRepository chapters;
    private final ChoiceRepository choices;
    private final ProgressRepository progress;
    private final CourseRepository courses;
    private final AccountService accounts;
    private final OpenRouterGradingClient grading;

    public PracticeService(PracticeRepository practice, CourseRepository courses, AccountService accounts,
            OpenRouterGradingClient grading, QuestionRepository questions, ChapterRepository chapters,
            ChoiceRepository choices, ProgressRepository progress) {
        this.practice = practice;
        this.courses = courses;
        this.accounts = accounts;
        this.grading = grading;
        this.questions = questions;
        this.chapters = chapters;
        this.choices = choices;
        this.progress = progress;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and principal.userId == #userId")
    public List<PracticeQuestionResponse> questions(int userId, int chapterId, boolean review) {
        if (!chapters.ownsChapter(userId, chapterId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Chapter unavailable.");
        }
        return responses(userId, questions.listQuestions(userId, chapterId, review));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and principal.userId == #userId")
    public List<PracticeQuestionResponse> courseReview(int userId, int courseId) {
        if (courses.findAvailableCourse(userId, courseId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Course unavailable.");
        }
        return responses(userId, questions.listCourseReview(userId, courseId));
    }

    @Transactional
    @PreAuthorize("isAuthenticated() and principal.userId == #userId")
    public AttemptResponse submit(int userId, int questionId, AttemptRequest request) {
        accounts.lockActiveAccount(userId);
        Question question = findQuestion(userId, questionId);
        String answer = request.getAnswer() == null ? null : request.getAnswer().strip();
        if (request.isSkip()) {
            answer = null;
        } else if (answer == null || answer.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter or select an answer.");
        }

        String requestId = request.getRequestId().toString();
        AnswerAttempt previous = practice.findByUserIdAndRequestId(userId, requestId).orElse(null);
        if (previous != null) {
            if (previous.getQuestionId() != questionId || !previous.getMode().equals(request.getMode())
                    || !Objects.equals(previous.getAnswer(), answer)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This request ID belongs to another answer.");
            }
            return toResponse(previous);
        }
        if (practice.countByUserIdAndStatusIn(userId, List.of("QUEUED", "RUNNING")) >= 10) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Wait for your pending answers before submitting more.");
        }
        if ("REVIEW".equals(request.getMode()) && !"INCORRECT".equals(question.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This question is no longer in review.");
        }
        if (question.getCorrectAnswer() == null || question.getCorrectAnswer().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An expected answer is missing for this question.");
        }

        boolean local = request.isSkip() || "MULTIPLE_CHOICE".equals(question.getType());
        if (!request.isSkip() && local && !isChoice(questionId, answer)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose one of the answer options.");
        }
        AnswerAttempt attempt = practice.save(new AnswerAttempt(userId, questionId, requestId, request.getMode(), answer,
                local ? "RUNNING" : "QUEUED"));
        if (local) {
            boolean correct = answer != null && answer.equalsIgnoreCase(question.getCorrectAnswer().strip());
            String explanation = question.getExplanation() == null ? "" : "\n" + question.getExplanation();
            AnswerGrade grade = new AnswerGrade(correct ? 100 : 0, null, null,
                    "Expected answer: " + question.getCorrectAnswer() + explanation);
            saveGrade(attempt, question, grade);
            attempt = practice.findById(attempt.getId()).orElseThrow();
        }
        return toResponse(attempt);
    }

    @Transactional
    void completeGrading(AnswerAttempt attempt, AnswerGrade grade) {
        accounts.lockActiveAccount(attempt.getUserId());
        Question current = findQuestion(attempt.getUserId(), attempt.getQuestionId());
        saveGrade(attempt, current, grade);
    }

    @PreAuthorize("isAuthenticated() and principal.userId == #userId")
    public AttemptResponse attempt(int userId, long id) {
        AnswerAttempt attempt = practice.findByUserIdAndId(userId, id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Answer unavailable."));
        findQuestion(userId, attempt.getQuestionId());
        return toResponse(attempt);
    }

    Question findQuestion(int userId, int questionId) {
        return questions.findQuestion(userId, questionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Question unavailable."));
    }

    @PreAuthorize("isAuthenticated() and principal.userId == #userId")
    public String explain(int userId, int questionId, long attemptId) {
        Question question = findQuestion(userId, questionId);
        AnswerAttempt attempt = practice.findByUserIdAndId(userId, attemptId)
                .filter(saved -> saved.getQuestionId() == questionId && "GRADED".equals(saved.getStatus())
                        && saved.getAnswer() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Graded answer unavailable."));
        if ("SHORT_ANSWER".equals(question.getType()) && attempt.getExplanation() != null
                && !attempt.getExplanation().isBlank()) {
            return attempt.getExplanation();
        }
        try {
            return grading.explain(question.getText(), question.getCorrectAnswer(), attempt.getAnswer());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Explanation interrupted. Try again.");
        } catch (IOException unavailable) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The explanation service is unavailable. Try again.");
        }
    }

    private boolean isChoice(int questionId, String answer) {
        return choices.findByQuestionIdAndTextIsNotNullOrderByIdAsc(questionId).stream()
                .map(Choice::getText).anyMatch(answer::equals);
    }

    private static AttemptResponse toResponse(AnswerAttempt attempt) {
        return new AttemptResponse(attempt.getId(), attempt.getStatus(), attempt.getScore(), attempt.getStrengths(),
                attempt.getImprovements(), attempt.getExplanation(), attempt.getXpAwarded(), attempt.getMode(), attempt.getAnswer());
    }

    private void saveGrade(AnswerAttempt attempt, Question question, AnswerGrade grade) {
        int chapterId = question.getChapter().getId();
        int courseId = question.getChapter().getCourse().getId();
        int xp = 0;
        if (grade.passed() && !"COMPLETED".equals(question.getStatus()) && "LESSON".equals(attempt.getMode())) {
            xp = XP_PER_CORRECT_ANSWER;
            progress.save(new ProgressEvent(attempt.getUserId(), courseId, xp));
        }
        questions.updateStatus(question.getId(), grade.passed() ? "COMPLETED" : "INCORRECT");
        if (questions.countByChapterIdAndStatusNotIn(chapterId, ANSWERED) == 0) {
            chapters.completeChapter(chapterId);
        } else {
            chapters.startChapter(chapterId);
        }
        courses.completeIfReady(courseId);
        if (practice.complete(attempt.getId(), grade.score(), grade.strengths(), grade.improvements(),
                grade.explanation(), xp) != 1) {
            throw new IllegalStateException("The answer attempt is no longer running.");
        }
    }

    private List<PracticeQuestionResponse> responses(int userId, List<Question> questions) {
        if (questions.isEmpty()) {
            return List.of();
        }
        int courseId = questions.getFirst().getChapter().getCourse().getId();
        Map<Integer, List<String>> choicesByQuestion = new HashMap<>();
        for (ChoiceRepository.QuestionChoice choice : choices.findCourseChoices(courseId)) {
            choicesByQuestion.computeIfAbsent(choice.getQuestionId(), id -> new ArrayList<>()).add(choice.getText());
        }
        Map<Integer, AnswerAttempt> attempts = new HashMap<>();
        for (AnswerAttempt attempt : practice.latestAttempts(userId, courseId)) {
            attempts.put(attempt.getQuestionId(), attempt);
        }
        List<PracticeQuestionResponse> responses = new ArrayList<>();
        for (Question question : questions) {
            AnswerAttempt saved = attempts.get(question.getId());
            responses.add(new PracticeQuestionResponse(question.getId(), question.getChapter().getId(), question.getText(),
                    question.getType(), question.getStatus(), choicesByQuestion.getOrDefault(question.getId(), List.of()),
                    saved == null ? null : toResponse(saved)));
        }
        return responses;
    }
}
