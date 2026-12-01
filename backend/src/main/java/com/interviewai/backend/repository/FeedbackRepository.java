// Feedback is removed through bulk cleanup queries.
package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.Feedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

// Supports feedback cleanup as part of account and course deletion.
public interface FeedbackRepository extends JpaRepository<Feedback, Integer> {

    // Account deletion covers feedback authored by the user or attached to their courses.
    @Modifying
    @Query(
            """
            delete from Feedback f where f.userId = :userId
                or f.courseId in (select c.id from Course c where c.userId = :userId)
            """)
    void deleteByUserOrOwnedCourse(int userId);

    // Course deletion clears feedback linked to that course.
    @Modifying
    @Query("delete from Feedback f where f.courseId = :courseId")
    void deleteForCourse(int courseId);
}
