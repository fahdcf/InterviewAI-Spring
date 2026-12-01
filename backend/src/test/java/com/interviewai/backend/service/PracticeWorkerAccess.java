package com.interviewai.backend.service;

import com.interviewai.backend.integration.ai.AnswerGrade;
import com.interviewai.backend.model.entity.AnswerAttempt;

public final class PracticeWorkerAccess {
    private PracticeWorkerAccess() {
    }

    public static void completeGrading(PracticeService practiceService, AnswerAttempt attempt, AnswerGrade answerGrade) {
        practiceService.completeGrading(attempt, answerGrade);
    }
}
