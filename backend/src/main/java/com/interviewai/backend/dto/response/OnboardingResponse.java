package com.interviewai.backend.dto.response;

// Saved settings shown when the candidate reopens onboarding.
public class OnboardingResponse {

    // The saved category is used to refill the interview type control.
    private final String interviewType;
    private final String language;
    private final String timeline;
    // The role or interview context is separate from the optional description.
    private final String context;
    private final String description;
    // The response reports CV presence without returning the extracted text.
    private final boolean hasCv;

    public OnboardingResponse(
            String interviewType,
            String language,
            String timeline,
            String context,
            String description,
            boolean hasCv) {
        this.interviewType = interviewType;
        this.language = language;
        this.timeline = timeline;
        this.context = context;
        this.description = description;
        this.hasCv = hasCv;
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

    public boolean isHasCv() {
        return hasCv;
    }
}
