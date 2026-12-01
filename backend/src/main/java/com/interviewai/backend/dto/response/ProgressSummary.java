package com.interviewai.backend.dto.response;

import java.util.List;

// Combines study totals with the data needed for the progress chart.
public record ProgressSummary(
        long totalXp,
        // Uses calendar dates in the application's time zone.
        int streak,
        int answered,
        // Counts completed questions separately from the answered total.
        int correct,
        int completedChapters,
        int totalCourses,
        // This is an estimate derived from practice activity.
        long estimatedMinutes,
        // Daily values fill the recent chart interval.
        List<DailyXp> recentXp) {

    public record DailyXp(String date, long xp) {}
}
