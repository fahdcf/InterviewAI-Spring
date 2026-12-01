package com.interviewai.backend.service;

import com.interviewai.backend.dto.response.AdminCourse;
import com.interviewai.backend.dto.response.AdminOverview;
import com.interviewai.backend.dto.response.AdminPage;
import com.interviewai.backend.dto.response.AdminUser;
import com.interviewai.backend.model.entity.Course;
import com.interviewai.backend.model.entity.Role;
import com.interviewai.backend.model.entity.UserAccount;
import com.interviewai.backend.repository.AccountRepository;
import com.interviewai.backend.repository.ChapterRepository;
import com.interviewai.backend.repository.CourseRepository;
import com.interviewai.backend.repository.DailyCount;
import com.interviewai.backend.repository.FeedbackRepository;
import com.interviewai.backend.repository.GoalRepository;
import com.interviewai.backend.repository.OnboardingRepository;
import com.interviewai.backend.repository.PracticeRepository;
import com.interviewai.backend.repository.ProgressRepository;
import com.interviewai.backend.repository.QuestionRepository;
import com.interviewai.backend.repository.RoleRepository;
import com.interviewai.backend.security.AccountAuthorization;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

// Handles staff searches, account changes, course management, and analytics.
@Service
public class AdminService {

    private static final int PAGE_SIZE = 20;
    private static final DateTimeFormatter DATE_TIME =
            new DateTimeFormatterBuilder()
                    .appendPattern("uuuu-MM-dd HH:mm:ss")
                    .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
                    .toFormatter();

    private final AccountRepository accountRepository;
    private final RoleRepository roleRepository;
    private final CourseRepository courseRepository;
    private final ChapterRepository chapterRepository;
    private final QuestionRepository questionRepository;
    private final ProgressRepository progressRepository;
    private final PracticeRepository practiceRepository;
    private final GoalRepository goalRepository;
    private final FeedbackRepository feedbackRepository;
    private final OnboardingRepository onboardingRepository;
    private final AccountAuthorization accountAuthorization;
    private final Clock clock;

    public AdminService(
            AccountRepository accountRepository,
            RoleRepository roleRepository,
            CourseRepository courseRepository,
            ChapterRepository chapterRepository,
            QuestionRepository questionRepository,
            ProgressRepository progressRepository,
            PracticeRepository practiceRepository,
            GoalRepository goalRepository,
            FeedbackRepository feedbackRepository,
            OnboardingRepository onboardingRepository,
            AccountAuthorization accountAuthorization,
            Clock clock) {
        this.accountRepository = accountRepository;
        this.roleRepository = roleRepository;
        this.courseRepository = courseRepository;
        this.chapterRepository = chapterRepository;
        this.questionRepository = questionRepository;
        this.progressRepository = progressRepository;
        this.practiceRepository = practiceRepository;
        this.goalRepository = goalRepository;
        this.feedbackRepository = feedbackRepository;
        this.onboardingRepository = onboardingRepository;
        this.accountAuthorization = accountAuthorization;
        this.clock = clock;
    }

    // Load a page of users, then fetch the roles for that page in one query.
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_users')")
    public AdminPage<AdminUser> users(String search, String status, String role, int page) {
        validatePage(page);
        validateStatus(status, "ACTIVE", "SUSPENDED");
        Page<AccountRepository.UserSummary> result =
                accountRepository.findAdminUsers(
                        searchPattern(search), status, role, PageRequest.of(page, PAGE_SIZE));
        if (result.isEmpty()) {
            return new AdminPage<>(List.of(), page, (int) result.getTotalElements());
        }
        List<Integer> ids =
                result.getContent().stream().map(AccountRepository.UserSummary::getId).toList();
        Map<Integer, List<String>> rolesByUser = new LinkedHashMap<>();
        for (AccountRepository.UserRole userRole : accountRepository.findRolesForUsers(ids)) {
            rolesByUser
                    .computeIfAbsent(userRole.getUserId(), id -> new ArrayList<>())
                    .add(userRole.getRole());
        }
        List<AdminUser> adminUsers =
                result.getContent().stream()
                        .map(
                                row ->
                                        toAdminUser(
                                                row,
                                                rolesByUser.getOrDefault(row.getId(), List.of())))
                        .toList();
        return new AdminPage<>(adminUsers, page, (int) result.getTotalElements());
    }

    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_users')")
    public AdminUser user(int id) {
        return accountRepository
                .findAdminUser(id)
                .map(summary -> toAdminUser(summary, accountRepository.findRoles(id)))
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "User unavailable."));
    }

    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_users')")
    public List<String> roles() {
        return roleRepository.findAllByOrderByNameAsc().stream().map(Role::getName).toList();
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_users')")
    public void editUser(int id, String email, String role, Boolean active) {
        UserAccount account = lockUser(id);
        // Authorize the edit against the target's roles while holding the account lock.
        List<String> currentRoles = accountRepository.findRoles(id);
        accountAuthorization.checkUserManagement(
                id, currentRoles, role, Boolean.FALSE.equals(active));
        if (role != null && !currentRoles.equals(List.of(role))) {
            Role requestedRole =
                    roleRepository
                            .findByName(role)
                            .filter(candidate -> candidate.getName().equals(role))
                            .orElseThrow(
                                    () ->
                                            new ResponseStatusException(
                                                    HttpStatus.FORBIDDEN,
                                                    "You cannot assign this role."));
            account.assignRole(requestedRole);
        }
        if (email != null) {
            account.setEmail(email.isBlank() ? null : email);
        }
        if (active != null && active != account.isActive()) {
            account.changeActive(active);
        }
    }

    // A full reset clears learning progress as well as the XP totals.
    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_users')")
    public void reset(int id, boolean allProgress) {
        lockUser(id);
        accountAuthorization.checkUserManagement(id, accountRepository.findRoles(id), null, false);
        progressRepository.resetXp(id);
        if (allProgress) {
            chapterRepository.resetProgress(id);
            questionRepository.resetProgress(id);
            courseRepository.reopenCompleted(id);
            practiceRepository.deleteForUser(id);
            goalRepository.resetProgress(id);
        }
    }

    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_courses')")
    public AdminPage<AdminCourse> courses(String search, String status, int page) {
        validatePage(page);
        validateStatus(status, "ACTIVE", "ARCHIVED", "COMPLETED");
        Page<CourseRepository.CourseDetails> result =
                courseRepository.findAdminCourses(
                        searchPattern(search), status, PageRequest.of(page, PAGE_SIZE));
        return new AdminPage<>(
                result.stream().map(AdminService::toAdminCourse).toList(),
                page,
                (int) result.getTotalElements());
    }

    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_courses')")
    public AdminCourse course(int id) {
        return courseRepository
                .findAdminCourse(id)
                .map(AdminService::toAdminCourse)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Course unavailable."));
    }

    private Course requireCourse(int id) {
        return courseRepository
                .findById(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Course unavailable."));
    }

    // Course changes lock the owning account to coordinate with candidate writes.
    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_courses')")
    public void changeCourse(int id, String status) {
        if (status.isBlank()) {
            throw new IllegalArgumentException("A course status is required.");
        }
        validateStatus(status, "ACTIVE", "ARCHIVED", "COMPLETED");
        Course course = requireCourse(id);
        accountRepository.lockById(course.getUserId());
        courseRepository.setCourseStatus(id, status);
    }

    @Transactional
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('manage_courses')")
    public void deleteCourse(int id) {
        Course course = requireCourse(id);
        accountRepository.lockById(course.getUserId());
        feedbackRepository.deleteForCourse(id);
        courseRepository.deleteCourse(id);
    }

    // Reporting periods start at local midnight before conversion to UTC.
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('SUPER_ADMIN') or hasAuthority('view_analytics')")
    public AdminOverview overview() {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime daily = utcStart(today);
        LocalDateTime weekly = utcStart(today.minusDays(6));
        LocalDateTime monthly = utcStart(today.withDayOfMonth(1));
        return new AdminOverview(
                (int) accountRepository.count(),
                accountRepository.countByActiveTrue(),
                accountRepository.countByCreatedAtGreaterThanEqual(daily),
                accountRepository.countByCreatedAtGreaterThanEqual(weekly),
                accountRepository.countByCreatedAtGreaterThanEqual(monthly),
                (int) courseRepository.count(),
                courseRepository.countByStatus("COMPLETED"),
                chapterRepository.countByStatus("COMPLETED"),
                (int) questionRepository.count(),
                questionRepository.countByStatusIn(List.of("COMPLETED", "INCORRECT")),
                progressRepository.averageXp(),
                categories(onboardingRepository.countInterviewTypes()),
                categories(onboardingRepository.countLanguages()),
                dailyCounts(accountRepository.countNewAccounts(weekly)),
                dailyCounts(progressRepository.countDailyUsage(weekly)));
    }

    // The target row stays locked while an administrative write is authorized.
    private UserAccount lockUser(int id) {
        return accountRepository
                .lockById(id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "User unavailable."));
    }

    private static AdminUser toAdminUser(AccountRepository.UserSummary row, List<String> roles) {
        return new AdminUser(
                row.getId(),
                row.getUsername(),
                row.getEmail(),
                Boolean.TRUE.equals(row.getActive()),
                row.getXp(),
                row.getCourseCount(),
                formatDateTime(row.getCreatedAt()),
                roles);
    }

    private static AdminCourse toAdminCourse(CourseRepository.CourseDetails row) {
        return new AdminCourse(
                row.getId(),
                row.getUserId(),
                row.getOwner(),
                row.getTitle(),
                row.getStatus(),
                row.getChapterCount(),
                row.getCompleted(),
                row.getQuestionCount(),
                formatDateTime(row.getCreatedAt()));
    }

    private static String formatDateTime(LocalDateTime value) {
        return value == null ? null : DATE_TIME.format(value);
    }

    private static Map<String, Long> categories(List<OnboardingRepository.CategoryCount> rows) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (OnboardingRepository.CategoryCount row : rows) {
            counts.put(row.getLabel(), row.getTotal());
        }
        return counts;
    }

    private static Map<String, Long> dailyCounts(List<DailyCount> rows) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (DailyCount row : rows) {
            counts.put(row.getDay().toString(), row.getTotal());
        }
        return counts;
    }

    private void validateStatus(String status, String... allowed) {
        if (!status.isBlank() && !List.of(allowed).contains(status)) {
            throw new IllegalArgumentException("Unknown status filter.");
        }
    }

    private void validatePage(int page) {
        if (page < 0 || page > 100_000) {
            throw new IllegalArgumentException("Invalid page.");
        }
    }

    // Builds the case-insensitive pattern used by the database search.
    private String searchPattern(String search) {
        return "%" + search.strip().toLowerCase(Locale.ROOT) + "%";
    }

    private LocalDateTime utcStart(LocalDate date) {
        return LocalDateTime.ofInstant(
                date.atStartOfDay(clock.getZone()).toInstant(), ZoneOffset.UTC);
    }
}
