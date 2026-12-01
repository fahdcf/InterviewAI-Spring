package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

// Stores a queued request and the generation worker's progress.
@Entity
@Table(
        name = "course_generation_jobs",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uq_course_job_request",
                        columnNames = {"user_id", "request_id"}))
public class GenerationJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private int userId;

    // Unique per user so a repeated request can find the same job.
    @Column(name = "request_id", length = 36, nullable = false)
    private String requestId;

    // The worker advances the job through guarded status updates.
    @Column(name = "status", length = 20, nullable = false)
    private String status;

    @Column(name = "progress", nullable = false)
    private int progress;

    @Column(name = "message", length = 255, nullable = false)
    private String message;

    // Interview inputs are captured when the request is queued.
    @Column(name = "interview_type", length = 50, nullable = false)
    private String interviewType;

    @Column(name = "language", length = 50, nullable = false)
    private String language;

    @Column(name = "timeline", length = 50, nullable = false)
    private String timeline;

    @Column(name = "context", columnDefinition = "text", nullable = false)
    private String context;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    // The job keeps its own CV snapshot while generation runs.
    @Column(name = "cv_text", columnDefinition = "text")
    private String cvText;

    // The course pair links are assigned together when saving succeeds.
    @Column(name = "technical_course_id")
    private Integer technicalCourseId;

    @Column(name = "softskills_course_id")
    private Integer softSkillsCourseId;

    @Column(
            name = "created_at",
            columnDefinition = "timestamp",
            insertable = false,
            updatable = false,
            nullable = false)
    private LocalDateTime createdAt;

    // The database tracks changes to the job row.
    @Column(
            name = "updated_at",
            columnDefinition = "timestamp",
            insertable = false,
            updatable = false,
            nullable = false)
    private LocalDateTime updatedAt;

    protected GenerationJob() {}

    public Long getId() {
        return id;
    }

    public int getUserId() {
        return userId;
    }

    public int getProgress() {
        return progress;
    }

    public String getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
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

    public Integer getTechnicalCourseId() {
        return technicalCourseId;
    }

    public Integer getSoftSkillsCourseId() {
        return softSkillsCourseId;
    }
}
