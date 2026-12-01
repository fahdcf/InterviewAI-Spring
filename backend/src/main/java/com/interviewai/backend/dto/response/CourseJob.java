package com.interviewai.backend.dto.response;

public record CourseJob(long id, int userId, String status, int progress, String message,
                        Integer technicalCourseId, Integer softSkillsCourseId) {
}
