package com.interviewai.backend.integration.ai;

/**
 * Represents a chapter outline (without questions).
 * Used in the first stage of multi-stage course generation.
 */
public class ChapterOutline {
    // The generator uses chapter order when requesting batches of questions.
    private int chapterNumber;
    private String name;
    // The description gives the question generator context for this chapter.
    private String description;

    public ChapterOutline() {}

    public ChapterOutline(int chapterNumber, String name, String description) {
        this.chapterNumber = chapterNumber;
        this.name = name;
        this.description = description;
    }

    public int getChapterNumber() {
        return chapterNumber;
    }

    public void setChapterNumber(int chapterNumber) {
        this.chapterNumber = chapterNumber;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    // Includes outline details when an instance is inspected as text.
    @Override
    public String toString() {
        return "ChapterOutline{"
                + "chapterNumber="
                + chapterNumber
                + ", name='"
                + name
                + '\''
                + ", description='"
                + description
                + '\''
                + '}';
    }
}
