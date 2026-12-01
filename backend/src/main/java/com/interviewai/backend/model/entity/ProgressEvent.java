package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

// A row of earned XP used to calculate totals and activity.
@Entity
@Table(name = "progress")
public class ProgressEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    // Account totals aggregate the rows belonging to this user.
    @Column(name = "user_id", nullable = false)
    private int userId;

    // A reward is attached to one course for persistence.
    @Column(name = "course_id", nullable = false)
    private int courseId;

    // Older records can have a null value, which is read as zero.
    @Column(name = "xp")
    private Integer xp;

    // The event date contributes to streak and chart calculations.
    @Column(
            name = "last_updated",
            columnDefinition = "timestamp",
            insertable = false,
            updatable = false,
            nullable = false)
    private LocalDateTime lastUpdated;

    protected ProgressEvent() {}

    public ProgressEvent(int userId, int courseId, Integer xp) {
        this.userId = userId;
        this.courseId = courseId;
        this.xp = xp;
    }

    public LocalDateTime getLastUpdated() {
        return lastUpdated;
    }

    public int getXp() {
        return xp == null ? 0 : xp;
    }
}
