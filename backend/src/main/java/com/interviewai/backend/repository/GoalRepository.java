package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.UserGoal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

// Reads and resets stored goals for individual accounts.
public interface GoalRepository extends JpaRepository<UserGoal, Integer> {

    // Only active goals appear in the candidate view.
    List<UserGoal> findByUserIdAndActiveTrueOrderByCreatedAtAscIdAsc(int userId);

    // A goal edit or removal must match the account that owns it.
    Optional<UserGoal> findByUserIdAndIdAndActiveTrue(int userId, int id);

    // Resets the stored values when an administrator clears progress.
    @Modifying
    @Query("update UserGoal g set g.startValue = 0, g.currentValue = 0 where g.userId = :userId")
    void resetProgress(int userId);
}
