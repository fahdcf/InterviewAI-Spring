package com.interviewai.backend.dto.response;

// One course row in the administration view.
public record AdminCourse(
        int id,
        // The owning account ID is useful even when a username is unavailable.
        int userId,
        String owner,
        String title,
        String status,
        int chapters,
        // Completed chapters drive the progress figure shown to staff.
        int completedChapters,
        int questions,
        // The display value is formatted on the backend.
        String created) {}
