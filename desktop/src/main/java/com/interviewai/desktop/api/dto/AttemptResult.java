package com.interviewai.desktop.api.dto;

// The desktop uses this result for both immediate and background grading.
public record AttemptResult(
        long id,
        // Queued or running results tell the practice screen to keep polling.
        String status,
        Integer score,
        String strengths,
        String improvements,
        String explanation,
        // Show any award with the grade for this attempt.
        int xpAwarded,
        String mode,
        // The stored answer lets the screen restore the previous submission.
        String answer) {}
