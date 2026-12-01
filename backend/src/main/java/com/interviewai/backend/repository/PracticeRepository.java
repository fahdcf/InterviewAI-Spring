package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.AnswerAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

// Stores answer attempts and their guarded grading transitions.
public interface PracticeRepository extends JpaRepository<AnswerAttempt, Long> {

    // Candidate reads scope the attempt to its owner.
    Optional<AnswerAttempt> findByUserIdAndId(int userId, long id);

    // Request IDs identify retries within the same candidate account.
    Optional<AnswerAttempt> findByUserIdAndRequestId(int userId, String requestId);

    Optional<AnswerAttempt> findFirstByStatusOrderByIdAsc(String status);

    int countByUserIdAndStatusIn(int userId, List<String> statuses);

    // Fetches the most recent attempt for each question in the course.
    @Query(
            """
            select a from AnswerAttempt a
            where a.id in (
                select max(p.id) from AnswerAttempt p join Question q on q.id = p.questionId
                where p.userId = :userId and q.chapter.course.id = :courseId group by p.questionId
            )
            """)
    List<AnswerAttempt> latestAttempts(int userId, int courseId);

    // Only a queued attempt can be claimed by a grader.
    @Transactional
    @Modifying
    @Query(
            "update AnswerAttempt a set a.status = 'RUNNING' where a.id = :id and a.status = 'QUEUED'")
    int start(long id);

    @Transactional
    @Modifying
    @Query(
            """
            update AnswerAttempt a set a.status = 'FAILED', a.explanation = :message
            where a.id = :id and a.status = 'RUNNING'
            """)
    void fail(long id, String message);

    // Work left running by a restart is marked failed for retry.
    @Transactional
    @Modifying
    @Query(
            """
            update AnswerAttempt a set a.status = 'FAILED', a.explanation = 'Grading was interrupted. Try again.'
            where a.status = 'RUNNING'
            """)
    void recoverInterruptedAttempts();

    // An attempt must still be running before a grade becomes final.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            """
            update AnswerAttempt a set a.status = 'GRADED', a.score = :score, a.strengths = :strengths,
                a.improvements = :improvements, a.explanation = :explanation, a.xpAwarded = :xp
            where a.id = :id and a.status = 'RUNNING'
            """)
    int complete(
            long id, int score, String strengths, String improvements, String explanation, int xp);

    // A full progress reset removes the user's saved answers.
    @Modifying
    @Query("delete from AnswerAttempt a where a.userId = :userId")
    void deleteForUser(int userId);
}
