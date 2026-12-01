package com.interviewai.desktop.api.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

// Ties the two courses generated for the same interview setup together.
@JsonIgnoreProperties(ignoreUnknown = true)
public class CoursePair {

    // The pairing record has its own ID in addition to the course IDs.
    private int id;
    // Identifies the technical practice track.
    private Integer technicalCourseId;
    // Identifies the companion behavioral track.
    private Integer softSkillsCourseId;

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public Integer getTechnicalCourseId() {
        return technicalCourseId;
    }

    public void setTechnicalCourseId(Integer technicalCourseId) {
        this.technicalCourseId = technicalCourseId;
    }

    public Integer getSoftSkillsCourseId() {
        return softSkillsCourseId;
    }

    public void setSoftSkillsCourseId(Integer softSkillsCourseId) {
        this.softSkillsCourseId = softSkillsCourseId;
    }
}
