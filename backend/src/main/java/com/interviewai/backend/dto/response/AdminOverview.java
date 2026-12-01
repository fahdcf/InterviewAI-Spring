package com.interviewai.backend.dto.response;

import java.util.Map;

// Summarizes the platform metrics shown in the administration dashboard.
public record AdminOverview(
        int users,
        int activeUsers,
        // Daily, weekly, and monthly figures use the application time zone.
        int dailySignups,
        int weeklySignups,
        int monthlySignups,
        int courses,
        // Completion counts describe stored learning progress.
        int completedCourses,
        int completedChapters,
        int questions,
        int answeredQuestions,
        // The aggregate is calculated by the backend across stored progress.
        double averageXp,
        // Category totals come from the saved onboarding preferences.
        Map<String, Long> interviewTypes,
        Map<String, Long> languages,
        // The trend maps pair each reporting date with its count.
        Map<String, Long> signupTrend,
        Map<String, Long> usageTrend) {}
