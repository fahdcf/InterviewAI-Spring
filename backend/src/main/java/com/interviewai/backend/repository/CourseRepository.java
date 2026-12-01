package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.Course;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

// Separates candidate availability queries from administration and cleanup.
public interface CourseRepository extends JpaRepository<Course, Integer> {

    // A null legacy status remains visible, while archived courses are excluded.
    String AVAILABLE =
            " where c.userId = :userId and (c.status is null or upper(c.status) <> 'ARCHIVED')";
    String SELECT_AVAILABLE = "select c from Course c" + AVAILABLE;

    @Query(SELECT_AVAILABLE + " order by c.createdAt desc, c.id desc")
    List<Course> findAvailableCourses(int userId);

    @Query(SELECT_AVAILABLE + " and c.id = :courseId")
    Optional<Course> findAvailableCourse(int userId, int courseId);

    // Checks visibility without materializing a course entity.
    @Query("select count(c) > 0 from Course c" + AVAILABLE + " and c.id = :courseId")
    boolean existsAvailableCourse(int userId, int courseId);

    int countByUserId(int userId);

    int countByStatus(String status);

    // The update requires at least one chapter and no unfinished chapters.
    @Modifying
    @Query(
            """
            update Course c set c.status = 'COMPLETED'
            where c.id = :courseId and (c.status is null or upper(c.status) <> 'ARCHIVED')
                and exists (select 1 from Chapter ch where ch.course = c)
                and not exists (select 1 from Chapter ch where ch.course = c
                    and (ch.status is null or ch.status <> 'COMPLETED'))
            """)
    void completeIfReady(int courseId);

    // A progress reset can reopen completed coursework.
    @Modifying
    @Query(
            "update Course c set c.status = 'ACTIVE' where c.userId = :userId and upper(c.status) = 'COMPLETED'")
    void reopenCompleted(int userId);

    @Modifying
    @Query("update Course c set c.status = :status where c.id = :id")
    void setCourseStatus(int id, String status);

    // The database handles dependent data when owned courses are removed.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Course c where c.userId = :userId")
    void deleteByOwner(int userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Course c where c.id = :id")
    void deleteCourse(int id);

    String ADMIN_COURSE =
            """
            select c.id as id, c.userId as userId, u.username as owner, c.title as title,
                   c.status as status, c.createdAt as createdAt,
                   (select count(ch) from Chapter ch where ch.course = c) as chapterCount,
                   (select count(ch) from Chapter ch where ch.course = c and ch.status = 'COMPLETED') as completed,
                   (select count(q) from Question q where q.chapter.course = c) as questionCount
            from Course c left join UserAccount u on u.id = c.userId
            """;

    String ADMIN_FILTER =
            """
            where (lower(coalesce(c.title, '')) like :search escape '\\'
                or lower(coalesce(u.username, '')) like :search escape '\\')
                and (:status = '' or upper(c.status) = :status)
            """;

    // The admin projection includes course totals and can include archived entries.
    @Query(
            value = ADMIN_COURSE + ADMIN_FILTER + " order by c.id desc",
            countQuery =
                    "select count(c) from Course c left join UserAccount u on u.id = c.userId "
                            + ADMIN_FILTER)
    Page<CourseDetails> findAdminCourses(String search, String status, Pageable page);

    @Query(ADMIN_COURSE + " where c.id = :id")
    Optional<CourseDetails> findAdminCourse(int id);

    interface CourseDetails {
        int getId();

        int getUserId();

        String getOwner();

        String getTitle();

        String getStatus();

        LocalDateTime getCreatedAt();

        int getChapterCount();

        int getCompleted();

        int getQuestionCount();
    }
}
