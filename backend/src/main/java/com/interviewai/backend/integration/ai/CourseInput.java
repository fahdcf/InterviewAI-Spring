package com.interviewai.backend.integration.ai;

// Carries the saved inputs that both generated courses share.
public class CourseInput {

    // Selects the interview category for the prompt.
    private final String interviewType;
    private final String language;
    // The preparation window helps shape the requested course.
    private final String timeline;
    // Required context describes the interview the user is preparing for.
    private final String context;
    private final String description;
    // Optional extracted CV text can tailor generated questions.
    private final String cvText;

    public CourseInput(
            String interviewType,
            String language,
            String timeline,
            String context,
            String description,
            String cvText) {
        this.interviewType = interviewType;
        this.language = language;
        this.timeline = timeline;
        this.context = context;
        this.description = description;
        this.cvText = cvText;
    }

    public String getInterviewType() {
        return interviewType;
    }

    public String getLanguage() {
        return language;
    }

    public String getTimeline() {
        return timeline;
    }

    public String getContext() {
        return context;
    }

    public String getDescription() {
        return description;
    }

    public String getCvText() {
        return cvText;
    }
}
