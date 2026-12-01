package com.interviewai.backend.integration.ai;

import java.util.List;

// A generated course held in memory until persistence succeeds.
public class GeneratedCourse {

    // The provider's title becomes the title displayed to the candidate.
    private final String title;
    // Chapter order is carried into the saved course.
    private final List<GeneratedChapter> chapters;

    // The worker constructs the full result before calling the save service.
    public GeneratedCourse(String title, List<GeneratedChapter> chapters) {
        this.title = title;
        this.chapters = chapters;
    }

    public String getTitle() {
        return title;
    }

    public List<GeneratedChapter> getChapters() {
        return chapters;
    }
}
