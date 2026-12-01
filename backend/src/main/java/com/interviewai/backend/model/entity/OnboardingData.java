package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// Stores one set of interview preferences per account.
@Entity
@Table(name = "onboarding_data")
public class OnboardingData {

    // The account ID is the primary key for the saved preferences.
    @Id
    @Column(name = "user_id")
    private Integer userId;

    @Column(name = "interview_type", length = 50, nullable = false)
    private String interviewType;

    @Column(name = "language", length = 50, nullable = false)
    private String language;

    @Column(name = "timeline", length = 50, nullable = false)
    private String timeline;

    // The candidate provides the role or other reason for the interview.
    @Column(name = "context", columnDefinition = "text")
    private String context;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    // This field represents the legacy path column.
    @Column(name = "cv_path", length = 500)
    private String cvPath;

    @Column(
            name = "created_at",
            columnDefinition = "timestamp",
            insertable = false,
            updatable = false,
            nullable = false)
    private LocalDateTime createdAt;

    // The database tracks preference updates.
    @Column(
            name = "updated_at",
            columnDefinition = "timestamp",
            insertable = false,
            updatable = false,
            nullable = false)
    private LocalDateTime updatedAt;

    protected OnboardingData() {}
}
