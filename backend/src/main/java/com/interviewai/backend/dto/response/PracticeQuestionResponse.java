package com.interviewai.backend.dto.response;

import java.util.List;

// A lesson or review item safe to send to the desktop.
public record PracticeQuestionResponse(
        int id,
        // Identifies the chapter this question belongs to, including in course-wide review.
        int chapterId,
        String text,
        // Distinguishes choice-based questions from those that accept a typed answer.
        String type,
        String status,
        // These are display choices. The correct answer is kept out of the question payload.
        List<String> choices,
        // A previous attempt can help restore the candidate's work.
        AttemptResponse savedAttempt) {}
