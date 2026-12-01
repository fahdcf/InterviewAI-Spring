package com.interviewai.backend.integration.ai;

import java.util.List;

// Validated question data ready for insertion into a generated chapter.
public class GeneratedQuestion {

    private final String text;
    // Determines the grading path later used by practice.
    private final String type;
    // The expected answer is stored for server-side grading.
    private final String answer;
    // The candidate can receive this feedback after attempting the question.
    private final String explanation;
    // Only multiple-choice questions need a set of options.
    private final List<String> choices;

    public GeneratedQuestion(
            String text, String type, String answer, String explanation, List<String> choices) {
        this.text = text;
        this.type = type;
        this.answer = answer;
        this.explanation = explanation;
        this.choices = choices;
    }

    public String getText() {
        return text;
    }

    public String getType() {
        return type;
    }

    public String getAnswer() {
        return answer;
    }

    public String getExplanation() {
        return explanation;
    }

    public List<String> getChoices() {
        return choices;
    }
}
