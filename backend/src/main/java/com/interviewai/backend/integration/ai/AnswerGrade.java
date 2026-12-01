package com.interviewai.backend.integration.ai;

// Represents feedback prepared by AI or by the local multiple-choice grader.
public record AnswerGrade(
        // Both grading paths record a score on the same scale.
        int score, String strengths, String improvements,
        // Contains feedback that can be shown after the answer is graded.
        String explanation) {

    // The cutoff is shared by answer state and XP calculation.
    public boolean passed() {
        return score >= 70;
    }
}
