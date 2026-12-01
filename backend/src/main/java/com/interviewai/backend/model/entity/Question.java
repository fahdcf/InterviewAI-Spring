package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// A question stored under one chapter of a generated course.
@Entity
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // Ownership follows this link to the chapter's course.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "chapter_id", nullable = false)
    private Chapter chapter;

    @Column(name = "question", columnDefinition = "text")
    private String text;

    // The type controls whether grading is local or queued.
    @Column(name = "question_type", length = 50)
    private String type;

    // This value stays on the backend until an authorized grading path uses it.
    @Column(name = "correct_answer", length = 255)
    private String correctAnswer;

    @Column(name = "explanation", columnDefinition = "text")
    private String explanation;

    // Progress and review queries use this state to select questions.
    @Column(name = "status", length = 30, nullable = false)
    private String status;

    // Daily quest progress uses the last question update time.
    @Column(
            name = "updated_at",
            columnDefinition = "datetime(6)",
            insertable = false,
            updatable = false,
            nullable = false)
    private LocalDateTime updatedAt;

    protected Question() {}

    public Question(
            Chapter chapter, String text, String type, String correctAnswer, String explanation) {
        this.chapter = chapter;
        this.text = text;
        this.type = type;
        this.correctAnswer = correctAnswer;
        this.explanation = explanation;
        this.status = "NOT_STARTED";
    }

    public Integer getId() {
        return id;
    }

    public Chapter getChapter() {
        return chapter;
    }

    public String getText() {
        return text;
    }

    public String getType() {
        return type;
    }

    public String getStatus() {
        return status;
    }

    public String getCorrectAnswer() {
        return correctAnswer;
    }

    public String getExplanation() {
        return explanation;
    }
}
