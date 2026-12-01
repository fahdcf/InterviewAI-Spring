package com.interviewai.backend.dto.response;

import java.util.List;

// A snapshot of dashboard selections and progress.
public class DashboardResponse {

    private final List<CourseSummary> courses;
    // The pairs connect technical courses to their soft-skills counterparts.
    private final List<CoursePair> pairs;
    // The server restores a saved course when it is still available.
    private final Integer activeCourseId;
    // The selection may be empty if the course has no chapters.
    private final Integer activeChapterId;
    private final List<ChapterSummary> chapters;
    private final long totalXp;
    // The streak counts consecutive activity dates.
    private final int streak;

    public DashboardResponse(
            List<CourseSummary> courses,
            List<CoursePair> pairs,
            Integer activeCourseId,
            Integer activeChapterId,
            List<ChapterSummary> chapters,
            long totalXp,
            int streak) {
        this.courses = courses;
        this.pairs = pairs;
        this.activeCourseId = activeCourseId;
        this.activeChapterId = activeChapterId;
        this.chapters = chapters;
        this.totalXp = totalXp;
        this.streak = streak;
    }

    public List<CourseSummary> getCourses() {
        return courses;
    }

    public List<CoursePair> getPairs() {
        return pairs;
    }

    public Integer getActiveCourseId() {
        return activeCourseId;
    }

    public Integer getActiveChapterId() {
        return activeChapterId;
    }

    public List<ChapterSummary> getChapters() {
        return chapters;
    }

    public long getTotalXp() {
        return totalXp;
    }

    public int getStreak() {
        return streak;
    }
}
