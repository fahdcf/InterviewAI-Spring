package com.interviewai.desktop.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// A compact course model for the desktop picker.
@JsonIgnoreProperties(ignoreUnknown = true)
public class CourseSummary {

    // Used when the selected course is sent back to the backend.
    private int id;
    // Displays the generated title in the dashboard.
    private String title;
    // The candidate can see whether the course is complete.
    private String status;

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
