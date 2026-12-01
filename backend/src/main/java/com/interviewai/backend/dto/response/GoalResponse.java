package com.interviewai.backend.dto.response;

// A stored goal combined with live progress for its metric.
public record GoalResponse(
        int id, String name,
                // Controls the metric and its unit in the desktop view.
                String type, int target,
                // Captures the baseline used for goals that measure progress since creation.
                int startValue,
                // The service calculates progress before returning the response.
                long currentValue) {}
