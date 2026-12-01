package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

// Queries questions through the course and chapter that own them.
public interface QuestionRepository extends JpaRepository<Question, Integer> {

    // Fetches the chapter and course needed by practice without extra lazy reads.
    String AVAILABLE =
            """
            select q from Question q join fetch q.chapter c join fetch c.course g
            where g.userId = :userId and (g.status is null or upper(g.status) <> 'ARCHIVED')
            """;

    @Query(
            AVAILABLE
                    + " and c.id = :chapterId and (:review = false or q.status = 'INCORRECT') order by q.id")
    List<Question> listQuestions(int userId, int chapterId, boolean review);

    // Only questions marked incorrect appear in course review.
    @Query(AVAILABLE + " and g.id = :courseId and q.status = 'INCORRECT' order by c.number, q.id")
    List<Question> listCourseReview(int userId, int courseId);

    // A single-question read enforces the same owner and archive scope as the lists.
    @Query(AVAILABLE + " and q.id = :questionId")
    Optional<Question> findQuestion(int userId, int questionId);

    int countByStatusIn(Collection<String> statuses);

    int countByChapterCourseUserIdAndStatusIn(int userId, Collection<String> statuses);

    int countByChapterCourseUserIdAndStatus(int userId, String status);

    int countByChapterIdAndStatusNotIn(int chapterId, Collection<String> statuses);

    // Counts questions after the current daily quest boundary.
    @Query(
            """
            select count(q) from Question q where q.chapter.course.userId = :userId
                and q.status in :statuses and q.updatedAt > :start
            """)
    int countUpdatedSince(int userId, Collection<String> statuses, LocalDateTime start);

    // Sub-second timestamps let the daily quest count answers submitted just after a claim.
    @Modifying
    @Query(
            value =
                    """
            UPDATE questions SET status = :status, updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id AND status <> 'COMPLETED'
            """,
            nativeQuery = true)
    void updateStatus(int id, String status);

    // Resets question status for all courses owned by the selected account.
    @Modifying
    @Query(
            value =
                    """
            UPDATE questions SET status = 'NOT_STARTED', updated_at = CURRENT_TIMESTAMP
            WHERE chapter_id IN (SELECT c.id FROM chapters c JOIN generated_courses g ON c.course_id = g.id
                WHERE g.user_id = :userId)
            """,
            nativeQuery = true)
    void resetProgress(int userId);
}
