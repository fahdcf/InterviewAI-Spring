package com.interviewai.backend.service;

import com.interviewai.backend.model.AnswerGrade;
import com.interviewai.backend.model.PracticeAttempt;

public final class PracticeWorkerAccess {
    private PracticeWorkerAccess() {
    }

    public static void completeGrading(PracticeService service, PracticeAttempt attempt, AnswerGrade grade) {
        service.completeGrading(attempt, grade);
    }
}
