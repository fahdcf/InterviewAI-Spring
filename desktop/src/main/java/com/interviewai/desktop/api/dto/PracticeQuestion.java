package com.interviewai.desktop.api.dto;

import java.util.List;

// A question that can be shown in lesson or review mode.
public record PracticeQuestion(
        int id,
        int chapterId,
        String text,
        // Determines whether to show options or a text input.
        String type,
        String status,
        // Contains display options for a multiple-choice question.
        List<String> choices,
        // A previous result is available when restoring the screen state.
        AttemptResult savedAttempt) {}
