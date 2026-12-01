package com.interviewai.backend.service;

import com.interviewai.backend.integration.ai.AnswerGrade;
import com.interviewai.backend.model.entity.AnswerAttempt;

// Exposes the package-level grading path to tests outside the service package.
public final class PracticeWorkerAccess {
    // The helper only provides a static test entry point.
    private PracticeWorkerAccess() {}

    // Run the same service operation used by the answer worker.
    public static void completeGrading(
            PracticeService practiceService, AnswerAttempt attempt, AnswerGrade answerGrade) {
        // Call the supplied service bean so Spring can apply its transaction.
        practiceService.completeGrading(attempt, answerGrade);
    }
}
