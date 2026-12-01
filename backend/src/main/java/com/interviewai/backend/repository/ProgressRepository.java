package com.interviewai.backend.repository;

import com.interviewai.backend.dto.response.LeaderboardEntry;
import com.interviewai.backend.model.entity.ProgressEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;

// Aggregates learning activity for candidate progress and admin reporting.
public interface ProgressRepository extends JpaRepository<ProgressEvent, Integer> {

    // Restricts the chart read to the recent reporting window.
    @Query(
            """
            select p from ProgressEvent p where p.userId = :userId and p.lastUpdated >= :start
            order by p.lastUpdated, p.id
            """)
    List<ProgressEvent> findRecentEvents(int userId, LocalDateTime start);

    int countByUserIdAndXpGreaterThan(int userId, int xp);

    // Sums awarded progress across the user's courses.
    @Query("select coalesce(sum(p.xp), 0) from ProgressEvent p where p.userId = :userId")
    long findTotalXp(int userId);

    @Query(
            """
            select coalesce((select sum(p.xp) from ProgressEvent p), 0) * 1.0
                / greatest((select count(u) from UserAccount u), 1)
            """)
    double averageXp();

    // The streak calculation only needs dates from positive XP rows.
    @Query(
            """
            select p.lastUpdated from ProgressEvent p where p.userId = :userId and p.xp > 0
            order by p.lastUpdated desc
            """)
    List<LocalDateTime> findActivityTimes(int userId);

    // The ranking is calculated and limited in the database.
    @Query(
            """
            select new com.interviewai.backend.dto.response.LeaderboardEntry(u.username, coalesce(sum(p.xp), 0))
            from UserAccount u left join ProgressEvent p on p.userId = u.id
            where u.active = true group by u.id, u.username
            order by coalesce(sum(p.xp), 0) desc, u.username
            """)
    List<LeaderboardEntry> leaderboard(Pageable page);

    // Groups active learners by date for the administration trend.
    @Query(
            """
            select cast(p.lastUpdated as LocalDate) as day, count(distinct p.userId) as total
            from ProgressEvent p where p.lastUpdated >= :start and p.xp > 0
            group by cast(p.lastUpdated as LocalDate) order by day
            """)
    List<DailyCount> countDailyUsage(LocalDateTime start);

    // An XP reset clears scores while the progress rows remain.
    @Modifying
    @Query("update ProgressEvent p set p.xp = 0 where p.userId = :userId")
    void resetXp(int userId);

    @Modifying
    @Query("delete from ProgressEvent p where p.userId = :userId")
    void deleteForUser(int userId);
}
