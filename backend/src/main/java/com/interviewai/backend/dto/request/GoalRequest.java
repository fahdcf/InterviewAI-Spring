package com.interviewai.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// The same payload is used when creating or editing a goal.
public record GoalRequest(
        // The limit matches the database field used for goal names.
        @NotBlank @Size(max = 255) String name,
        // The metric determines how the service calculates progress.
        @NotBlank @Pattern(regexp = "QUESTIONS|XP|CHAPTERS|TIME|COURSES|STREAK") String type,
        // Targets must be positive for every supported metric.
        @Positive int target) {}
