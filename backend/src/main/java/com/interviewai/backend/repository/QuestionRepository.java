package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuestionRepository extends JpaRepository<Question, Integer> {

    String AVAILABLE = """
            select q from Question q join fetch q.chapter c join fetch c.course g
            where g.userId = :userId and (g.status is null or upper(g.status) <> 'ARCHIVED')
            """;

    @Query(AVAILABLE + " and c.id = :chapterId and (:review = false or q.status = 'INCORRECT') order by q.id")
    List<Question> listQuestions(int userId, int chapterId, boolean review);

    @Query(AVAILABLE + " and g.id = :courseId and q.status = 'INCORRECT' order by c.number, q.id")
    List<Question> listCourseReview(int userId, int courseId);

    @Query(AVAILABLE + " and q.id = :questionId")
    Optional<Question> findQuestion(int userId, int questionId);

    int countByStatusIn(Collection<String> statuses);
    int countByChapterCourseUserIdAndStatusIn(int userId, Collection<String> statuses);
    int countByChapterCourseUserIdAndStatus(int userId, String status);
    int countByChapterIdAndStatusNotIn(int chapterId, Collection<String> statuses);
    @Query("""
            select count(q) from Question q where q.chapter.course.userId = :userId
                and q.status in :statuses and q.updatedAt > :start
            """)
    int countUpdatedSince(int userId, Collection<String> statuses, LocalDateTime start);

    @Modifying
    @Query(value = """
            UPDATE questions SET status = :status, updated_at = CURRENT_TIMESTAMP(6)
            WHERE id = :id AND status <> 'COMPLETED'
            """, nativeQuery = true)
    void updateStatus(int id, String status);

    @Modifying
    @Query(value = """
            UPDATE questions SET status = 'NOT_STARTED', updated_at = CURRENT_TIMESTAMP
            WHERE chapter_id IN (SELECT c.id FROM chapters c JOIN generated_courses g ON c.course_id = g.id
                WHERE g.user_id = :userId)
            """, nativeQuery = true)
    void resetProgress(int userId);
}
