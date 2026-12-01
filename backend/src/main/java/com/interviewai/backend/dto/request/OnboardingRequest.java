package com.interviewai.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Preferences used to prepare the next course pair.
public class OnboardingRequest {

    // The interview category shapes the generation prompt.
    @NotBlank
    @Pattern(regexp = "JOB|VISA|INTERNSHIP|UNIVERSITY")
    private String interviewType;

    // Selects the language used for generated learning material.
    @NotBlank
    @Pattern(regexp = "ENGLISH|FRENCH|ARABIC|SPANISH")
    private String language;

    // The preparation window is passed to the course generator.
    @NotBlank
    @Pattern(regexp = "TOMORROW|THIS_WEEK|LATER")
    private String timeline;

    // This is the candidate's required role, program, or other interview context.
    @NotBlank(message = "Enter your interview context.")
    @Size(max = 2000)
    private String context;

    @Size(max = 4000)
    private String description;

    // An explicit flag distinguishes CV deletion from leaving the current CV in place.
    private boolean removeCv;

    public String getInterviewType() {
        return interviewType;
    }

    public void setInterviewType(String interviewType) {
        this.interviewType = interviewType;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public String getTimeline() {
        return timeline;
    }

    public void setTimeline(String timeline) {
        this.timeline = timeline;
    }

    public String getContext() {
        return context;
    }

    public void setContext(String context) {
        this.context = context;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isRemoveCv() {
        return removeCv;
    }

    public void setRemoveCv(boolean removeCv) {
        this.removeCv = removeCv;
    }
}
