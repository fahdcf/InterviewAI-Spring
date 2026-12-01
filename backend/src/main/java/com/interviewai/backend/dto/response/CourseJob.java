package com.interviewai.backend.dto.response;

// The public snapshot that the desktop polls during course generation.
public record CourseJob(
        long id,
        int userId,
        // The status determines whether the desktop polls, retries, or opens the dashboard.
        String status,
        // A percentage reflects the worker stage rather than a count of saved courses.
        int progress,
        // The worker provides a short status label for the desktop.
        String message,
        // The two course links are populated together when generation succeeds.
        Integer technicalCourseId,
        Integer softSkillsCourseId) {}
