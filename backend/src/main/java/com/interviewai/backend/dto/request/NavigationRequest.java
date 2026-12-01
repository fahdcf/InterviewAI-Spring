package com.interviewai.backend.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

// Saves the candidate's place so the dashboard can reopen it.
public class NavigationRequest {

    // The selected course must belong to the authenticated account.
    @NotNull(message = "Select a course.")
    @Positive(message = "Select a valid course.")
    private Integer courseId;

    // Omit the chapter to save only the course selection.
    @Positive(message = "Select a valid chapter.")
    private Integer chapterId;

    public Integer getCourseId() {
        return courseId;
    }

    public void setCourseId(Integer courseId) {
        this.courseId = courseId;
    }

    public Integer getChapterId() {
        return chapterId;
    }

    // The backend checks that a supplied chapter belongs to the selected course.
    public void setChapterId(Integer chapterId) {
        this.chapterId = chapterId;
    }
}
