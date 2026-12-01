package com.interviewai.backend.integration.ai;

import java.util.List;

// Intermediate chapter data before the course pair is saved.
public class GeneratedChapter {

    // Preserves the position from the generated outline.
    private final int number;
    private final String name;
    // Stores the explanation of what the chapter covers.
    private final String description;
    // Holds the validated questions assigned to the chapter.
    private final List<GeneratedQuestion> questions;

    public GeneratedChapter(
            int number, String name, String description, List<GeneratedQuestion> questions) {
        this.number = number;
        this.name = name;
        this.description = description;
        this.questions = questions;
    }

    public int getNumber() {
        return number;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public List<GeneratedQuestion> getQuestions() {
        return questions;
    }
}
