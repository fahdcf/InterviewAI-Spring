// The dashboard uses pairs to restore the candidate's course selection.
package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.InterviewPrep;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

// Persists links between technical and soft-skills courses.
public interface InterviewPrepRepository
        // Ordinary repository saves are used when publishing the pair.
        extends JpaRepository<InterviewPrep, Integer> {

    // Selects only the signed-in user's pairs with newest entries first.
    List<InterviewPrep> findByUserIdOrderByCreatedAtDescIdDesc(int userId);
}
