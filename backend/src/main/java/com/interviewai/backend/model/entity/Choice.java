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

// A persisted option for a multiple-choice question.
@Entity
@Table(name = "choices")
public class Choice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // Course review finds choices through this owning question.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    // This text is safe to show to the candidate.
    @Column(name = "choice_text", length = 255)
    private String text;

    // The save service stores provider options alongside each generated question.
    protected Choice() {}

    public Choice(Question question, String text) {
        this.question = question;
        this.text = text;
    }

    public String getText() {
        return text;
    }
}
