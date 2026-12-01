package com.interviewai.backend.dto.response;

// Links the two course tracks produced for one interview setup.
public class CoursePair {

    // This is the pairing record ID, separate from either course ID.
    private final int id;
    // Points to the technical track in the pair.
    private final Integer technicalCourseId;
    // Points to the companion track focused on behavioral interview practice.
    private final Integer softSkillsCourseId;

    public CoursePair(int id, Integer technicalCourseId, Integer softSkillsCourseId) {
        this.id = id;
        this.technicalCourseId = technicalCourseId;
        this.softSkillsCourseId = softSkillsCourseId;
    }

    public int getId() {
        return id;
    }

    public Integer getTechnicalCourseId() {
        return technicalCourseId;
    }

    public Integer getSoftSkillsCourseId() {
        return softSkillsCourseId;
    }
}
