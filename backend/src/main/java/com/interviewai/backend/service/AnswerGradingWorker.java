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

@Service
public class AnswerGradingWorker {

    private static final Logger LOG = LoggerFactory.getLogger(AnswerGradingWorker.class);
    private final PracticeRepository practiceRepository;
    private final PracticeService practiceService;
    private final OpenRouterGradingClient openRouterGradingClient;

    public AnswerGradingWorker(PracticeRepository practiceRepository, PracticeService practiceService,
            OpenRouterGradingClient openRouterGradingClient) {
        this.practiceRepository = practiceRepository;
        this.practiceService = practiceService;
        this.openRouterGradingClient = openRouterGradingClient;
    }

    @PostConstruct
    void recover() {
        practiceRepository.recoverInterruptedAttempts();
    }

    @Scheduled(fixedDelay = 750)
    public void processNextAttempt() {
        practiceRepository.findFirstByStatusOrderByIdAsc("QUEUED").ifPresent(this::grade);
    }

    private void grade(AnswerAttempt attempt) {
        if (practiceRepository.start(attempt.getId()) != 1) {
            return;
        }
        try {
            Question question = practiceService.findQuestion(attempt.getUserId(), attempt.getQuestionId());
            practiceService.completeGrading(attempt, openRouterGradingClient.grade(question.getText(), question.getCorrectAnswer(), attempt.getAnswer()));
        } catch (IOException error) {
            practiceRepository.fail(attempt.getId(), "Grading is unavailable. Check the backend provider and try again.");
        } catch (InterruptedException error) {
            practiceRepository.fail(attempt.getId(), "Grading was interrupted. Try again.");
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            LOG.error("Saving answer attempt {} failed ({})", attempt.getId(), error.getClass().getSimpleName());
            practiceRepository.fail(attempt.getId(), "Could not save feedback. Try again.");
        }
    }
}
