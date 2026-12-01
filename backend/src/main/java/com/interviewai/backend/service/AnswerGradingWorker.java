package com.interviewai.backend.service;

import com.interviewai.backend.integration.ai.OpenRouterGradingClient;
import com.interviewai.backend.model.entity.AnswerAttempt;
import com.interviewai.backend.model.entity.Question;
import com.interviewai.backend.repository.PracticeRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;

// Processes pending short answers outside the candidate's HTTP request.
@Service
public class AnswerGradingWorker {

    private static final Logger LOG = LoggerFactory.getLogger(AnswerGradingWorker.class);
    private final PracticeRepository practiceRepository;
    private final PracticeService practiceService;
    private final OpenRouterGradingClient openRouterGradingClient;

    public AnswerGradingWorker(
            PracticeRepository practiceRepository,
            PracticeService practiceService,
            OpenRouterGradingClient openRouterGradingClient) {
        this.practiceRepository = practiceRepository;
        this.practiceService = practiceService;
        this.openRouterGradingClient = openRouterGradingClient;
    }

    // Attempts interrupted by a restart become retryable failures.
    @PostConstruct
    void recover() {
        practiceRepository.recoverInterruptedAttempts();
    }

    // The scheduler takes the oldest queued attempt on each pass.
    @Scheduled(fixedDelay = 750)
    public void processNextAttempt() {
        practiceRepository.findFirstByStatusOrderByIdAsc("QUEUED").ifPresent(this::grade);
    }

    // The database transition decides whether this worker can process the attempt.
    private void grade(AnswerAttempt attempt) {
        if (practiceRepository.start(attempt.getId()) != 1) {
            return;
        }

        try {
            // Recheck access because a queued answer may outlive its question or course.
            Question question =
                    practiceService.findQuestion(attempt.getUserId(), attempt.getQuestionId());
            practiceService.completeGrading(
                    attempt,
                    openRouterGradingClient.grade(
                            question.getText(), question.getCorrectAnswer(), attempt.getAnswer()));
        } catch (IOException error) {
            practiceRepository.fail(
                    attempt.getId(),
                    "Grading is unavailable. Check the backend provider and try again.");
        } catch (InterruptedException error) {
            practiceRepository.fail(attempt.getId(), "Grading was interrupted. Try again.");
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            LOG.error(
                    "Saving answer attempt {} failed ({})",
                    attempt.getId(),
                    error.getClass().getSimpleName());
            practiceRepository.fail(attempt.getId(), "Could not save feedback. Try again.");
        }
    }
}
