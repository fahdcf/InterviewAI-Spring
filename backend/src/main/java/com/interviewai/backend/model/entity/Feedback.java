package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// Maps existing feedback records so account and course cleanup can remove them.
@Entity
@Table(name = "feedback")
public class Feedback {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // Feedback may point to the account that left it.
    @Column(name = "user_id")
    private Integer userId;

    // Feedback may also reference a course owned by a different account.
    @Column(name = "course_id")
    private Integer courseId;

    @Column(name = "message", columnDefinition = "text")
    private String message;

    // The schema supplies the creation timestamp.
    @Column(
            name = "created_at",
            columnDefinition = "timestamp",
            insertable = false,
            updatable = false,
            nullable = false)
    private LocalDateTime createdAt;

    protected Feedback() {}
}
