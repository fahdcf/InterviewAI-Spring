package com.interviewai.backend.dto.response;

// Compact course data used by the candidate dashboard.
public class CourseSummary {

    // The ID is sent back when the candidate opens a course.
    private final int id;
    // The displayed title comes from generated course content.
    private final String title;
    // The lifecycle state is used in the course picker and progress display.
    private final String status;

    public CourseSummary(int id, String title, String status) {
        this.id = id;
        this.title = title;
        this.status = status;
    }

    public int getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public String getStatus() {
        return status;
    }
}
