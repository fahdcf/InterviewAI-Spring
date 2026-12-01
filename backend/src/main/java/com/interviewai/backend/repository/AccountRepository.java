package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.UserAccount;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

// Reads identity, authorities, and account administration data.
public interface AccountRepository extends JpaRepository<UserAccount, Integer> {

    Optional<UserAccount> findByUsername(String username);

    Optional<UserAccount> findByEmail(String email);

    int countByActiveTrue();

    int countByCreatedAtGreaterThanEqual(LocalDateTime start);

    // Login first checks username and then the email address.
    default Optional<UserAccount> findByLogin(String identifier) {
        return findByUsername(identifier).or(() -> findByEmail(identifier));
    }

    // Candidate writes and administrative edits can lock the same account row.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> lockById(int id);

    @Query("select r.name from UserAccount u join u.roles r where u.id = :userId order by r.name")
    List<String> findRoles(int userId);

    // Deduplicates permissions granted through multiple roles.
    @Query(
            """
            select distinct p.name from UserAccount u join u.roles r join r.permissions p
            where u.id = :userId order by p.name
            """)
    List<String> findPermissions(int userId);

    // The supplied old hash prevents a concurrent password change from being overwritten.
    @Transactional
    @Modifying
    @Query(
            "update UserAccount u set u.passwordHash = :newHash where u.id = :userId and u.passwordHash = :oldHash")
    void upgradePasswordHash(int userId, String oldHash, String newHash);

    String ADMIN_USER =
            """
            select u.id as id, u.username as username, u.email as email, u.active as active, u.createdAt as createdAt,
                   (select coalesce(sum(p.xp), 0) from ProgressEvent p where p.userId = u.id) as xp,
                   (select count(c) from Course c where c.userId = u.id) as courseCount
            from UserAccount u
            """;
    String ADMIN_FILTER =
            """
            where (lower(u.username) like :search escape '\\'
                or lower(coalesce(u.email, '')) like :search escape '\\')
                and (:status = '' or u.active = case when :status = 'ACTIVE' then true else false end)
                and (:role = '' or exists (select 1 from u.roles r where r.name = :role))
            """;

    // Database-side paging keeps administration searches bounded.
    @Query(
            value = ADMIN_USER + ADMIN_FILTER + " order by u.id desc",
            countQuery = "select count(u) from UserAccount u " + ADMIN_FILTER)
    Page<UserSummary> findAdminUsers(String search, String status, String role, Pageable page);

    @Query(ADMIN_USER + " where u.id = :id")
    Optional<UserSummary> findAdminUser(int id);

    // Fetch roles for the entire page instead of one account at a time.
    @Query(
            """
            select u.id as userId, r.name as role from UserAccount u join u.roles r
            where u.id in :ids order by r.name
            """)
    List<UserRole> findRolesForUsers(List<Integer> ids);

    // Groups signup totals for the daily admin trend.
    @Query(
            """
            select cast(u.createdAt as LocalDate) as day, count(u) as total
            from UserAccount u where u.createdAt >= :start
            group by cast(u.createdAt as LocalDate) order by day
            """)
    List<DailyCount> countNewAccounts(LocalDateTime start);

    interface UserSummary {
        int getId();

        String getUsername();

        String getEmail();

        Boolean getActive();

        LocalDateTime getCreatedAt();

        long getXp();

        int getCourseCount();
    }

    interface UserRole {
        int getUserId();

        String getRole();
    }
}
