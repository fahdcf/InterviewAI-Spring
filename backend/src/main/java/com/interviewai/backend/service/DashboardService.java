package com.interviewai.backend.service;

import com.interviewai.backend.dto.request.NavigationRequest;
import com.interviewai.backend.dto.response.ChapterSummary;
import com.interviewai.backend.dto.response.CoursePair;
import com.interviewai.backend.dto.response.CourseSummary;
import com.interviewai.backend.dto.response.DashboardResponse;
import com.interviewai.backend.model.entity.Course;
import com.interviewai.backend.model.entity.UserAccount;
import com.interviewai.backend.repository.ChapterRepository;
import com.interviewai.backend.repository.CourseRepository;
import com.interviewai.backend.repository.InterviewPrepRepository;
import com.interviewai.backend.repository.ProgressRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Assembles the candidate dashboard and restores the last available lesson.
@Service
public class DashboardService {

    private final CourseRepository courseRepository;
    private final AccountService accountService;
    private final ChapterRepository chapterRepository;
    private final InterviewPrepRepository interviewPrepRepository;
    private final ProgressRepository progressRepository;
    private final Clock clock;

    public DashboardService(
            CourseRepository courseRepository,
            AccountService accountService,
            ChapterRepository chapterRepository,
            InterviewPrepRepository interviewPrepRepository,
            ProgressRepository progressRepository,
            Clock clock) {
        this.courseRepository = courseRepository;
        this.accountService = accountService;
        this.chapterRepository = chapterRepository;
        this.interviewPrepRepository = interviewPrepRepository;
        this.progressRepository = progressRepository;
        this.clock = clock;
    }

    // Combines course, chapter, and XP information for one dashboard response.
    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public DashboardResponse load(int userId) {
        List<CourseSummary> courseSummaries = readCourseSummaries(userId);
        List<CoursePair> coursePairs =
                interviewPrepRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId).stream()
                        .map(
                                pair ->
                                        new CoursePair(
                                                pair.getId(),
                                                pair.getTechnicalCourseId(),
                                                pair.getSoftSkillsCourseId()))
                        .toList();
        UserAccount saved = accountService.findActiveAccount(userId);

        Integer courseId = findActiveCourse(courseSummaries, coursePairs, saved.getLastCourseId());
        List<ChapterSummary> chapterSummaries =
                courseId == null ? List.of() : readChapters(courseId);
        Integer chapterId =
                findActiveChapter(
                        chapterSummaries,
                        courseId != null && courseId.equals(saved.getLastCourseId())
                                ? saved.getLastChapterId()
                                : null);
        return new DashboardResponse(
                courseSummaries,
                coursePairs,
                courseId,
                chapterId,
                chapterSummaries,
                progressRepository.findTotalXp(userId),
                calculateStreak(
                        activityDates(userId, progressRepository, clock), LocalDate.now(clock)));
    }

    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public List<CourseSummary> listCourses(int userId) {
        return readCourseSummaries(userId);
    }

    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public CourseSummary getCourse(int userId, int courseId) {
        return courseRepository
                .findAvailableCourse(userId, courseId)
                .map(DashboardService::toSummary)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Course unavailable."));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public List<ChapterSummary> listChapters(int userId, int courseId) {
        requireAvailableCourse(userId, courseId);
        return readChapters(courseId);
    }

    // Check that the selected chapter belongs to the available course before saving.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public void saveLocation(int userId, NavigationRequest navigationRequest) {
        UserAccount account = accountService.lockActiveAccount(userId);
        int courseId = navigationRequest.getCourseId();
        Integer chapterId = navigationRequest.getChapterId();
        requireAvailableCourse(userId, courseId);
        if (chapterId != null && !chapterRepository.existsByIdAndCourseId(chapterId, courseId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Chapter unavailable for this course.");
        }
        account.saveLocation(courseId, chapterId);
    }

    private static CourseSummary toSummary(Course course) {
        return new CourseSummary(course.getId(), course.getTitle(), course.getStatus());
    }

    private List<CourseSummary> readCourseSummaries(int userId) {
        return courseRepository.findAvailableCourses(userId).stream()
                .map(DashboardService::toSummary)
                .toList();
    }

    private void requireAvailableCourse(int userId, int courseId) {
        if (!courseRepository.existsAvailableCourse(userId, courseId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Course unavailable.");
        }
    }

    // Chapter summaries carry counts used to render progress in the desktop.
    private List<ChapterSummary> readChapters(int courseId) {
        return chapterRepository.findChapters(courseId).stream()
                .map(
                        chapter ->
                                new ChapterSummary(
                                        chapter.getId(),
                                        chapter.getNumber(),
                                        chapter.getName(),
                                        chapter.getDescription(),
                                        chapter.getStatus(),
                                        chapter.getQuestionCount(),
                                        chapter.getAnsweredCount()))
                .toList();
    }

    // Convert timestamps before deriving the local calendar dates.
    static List<LocalDate> activityDates(
            int userId, ProgressRepository progressRepository, Clock clock) {
        return progressRepository.findActivityTimes(userId).stream()
                .map(
                        time ->
                                time.atOffset(ZoneOffset.UTC)
                                        .atZoneSameInstant(clock.getZone())
                                        .toLocalDate())
                .distinct()
                .toList();
    }

    // Try the saved course, then a surviving course from a recent pair.
    private Integer findActiveCourse(
            List<CourseSummary> courseSummaries, List<CoursePair> coursePairs, Integer savedId) {
        Set<Integer> ids = new HashSet<>();
        for (CourseSummary courseSummary : courseSummaries) {
            ids.add(courseSummary.getId());
        }
        if (ids.contains(savedId)) {
            return savedId;
        }
        for (CoursePair coursePair : coursePairs) {
            if (ids.contains(coursePair.getTechnicalCourseId())) {
                return coursePair.getTechnicalCourseId();
            }
            if (ids.contains(coursePair.getSoftSkillsCourseId())) {
                return coursePair.getSoftSkillsCourseId();
            }
        }
        return courseSummaries.isEmpty() ? null : courseSummaries.getFirst().getId();
    }

    // Prefer the saved chapter, then the first unfinished one.
    private Integer findActiveChapter(List<ChapterSummary> chapterSummaries, Integer savedId) {
        for (ChapterSummary chapterSummary : chapterSummaries) {
            if (savedId != null && chapterSummary.getId() == savedId) {
                return savedId;
            }
        }
        for (ChapterSummary chapterSummary : chapterSummaries) {
            if (!"COMPLETED".equals(chapterSummary.getStatus())) {
                return chapterSummary.getId();
            }
        }
        return chapterSummaries.isEmpty() ? null : chapterSummaries.getLast().getId();
    }

    // A streak may start today or yesterday and ends at the first gap.
    static int calculateStreak(List<LocalDate> activityDates, LocalDate today) {
        if (activityDates.isEmpty()) {
            return 0;
        }
        LocalDate day = activityDates.getFirst();
        if (!day.equals(today) && !day.equals(today.minusDays(1))) {
            return 0;
        }
        int streak = 0;
        for (LocalDate date : activityDates) {
            if (!date.equals(day)) {
                break;
            }
            streak++;
            day = day.minusDays(1);
        }
        return streak;
    }
}
