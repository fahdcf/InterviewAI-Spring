package com.interviewai.desktop.api.dto;

// Represents the settings form and the associated CV state.
public class OnboardingPreferences {

    private String interviewType;
    private String language;
    private String timeline;
    // Provide the candidate's role, program, or other interview context.
    private String context;
    private String description;
    // The server reports whether saved CV text is available.
    private boolean hasCv;
    // The client sends this flag to request removal of the stored CV.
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

    public boolean isHasCv() {
        return hasCv;
    }

    public void setHasCv(boolean hasCv) {
        this.hasCv = hasCv;
    }

    public boolean isRemoveCv() {
        return removeCv;
    }

    public void setRemoveCv(boolean removeCv) {
        this.removeCv = removeCv;
    }
}
