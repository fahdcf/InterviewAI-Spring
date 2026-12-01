package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// A generated technical or soft-skills course.
@Entity
@Table(name = "generated_courses")
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // The ID is stored directly and is used by owner-scoped queries.
    @Column(name = "user_id", nullable = false)
    private int userId;

    @Column(name = "course_title", length = 255)
    private String title;

    // Status controls visibility and whether all chapters have been completed.
    @Column(name = "status", length = 50)
    private String status;

    // The database timestamp is used to order the candidate's courses.
    @Column(
            name = "created_at",
            columnDefinition = "datetime",
            insertable = false,
            updatable = false)
    private LocalDateTime createdAt;

    protected Course() {}

    public Course(int userId, String title, String status) {
        this.userId = userId;
        this.title = title;
        this.status = status;
    }

    public Integer getId() {
        return id;
    }

    public int getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getStatus() {
        return status;
    }
}
