package com.interviewai.backend.dto.response;

// The same shape represents immediate and background grading results.
public record AttemptResponse(
        long id,
        // A queued or running attempt can be polled until it finishes.
        String status,
        // A score becomes available when grading succeeds.
        Integer score,
        String strengths,
        String improvements,
        String explanation,
        // The award reflects XP granted for this attempt alone.
        int xpAwarded,
        String mode,
        // A skipped question can have no saved answer.
        String answer) {}
