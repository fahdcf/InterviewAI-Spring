package com.interviewai.backend.service;

import com.interviewai.backend.dto.request.GoalRequest;
import com.interviewai.backend.dto.response.GoalResponse;
import com.interviewai.backend.dto.response.LeaderboardEntry;
import com.interviewai.backend.dto.response.ProgressSummary;
import com.interviewai.backend.dto.response.ProgressSummary.DailyXp;
import com.interviewai.backend.model.entity.ProgressEvent;
import com.interviewai.backend.model.entity.UserGoal;
import com.interviewai.backend.repository.ChapterRepository;
import com.interviewai.backend.repository.CourseRepository;
import com.interviewai.backend.repository.GoalRepository;
import com.interviewai.backend.repository.QuestionRepository;
import com.interviewai.backend.repository.ProgressRepository;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Calculates candidate progress and manages goals.
@Service
public class ProgressService {

    private static final List<String> ANSWERED = List.of("COMPLETED", "INCORRECT");
    private final ProgressRepository progressRepository;
    private final QuestionRepository questionRepository;
    private final ChapterRepository chapterRepository;
    private final CourseRepository courseRepository;
    private final GoalRepository goalRepository;
    private final AccountService accountService;
    private final Clock clock;

    public ProgressService(
            ProgressRepository progressRepository,
            QuestionRepository questionRepository,
            ChapterRepository chapterRepository,
            CourseRepository courseRepository,
            GoalRepository goalRepository,
            AccountService accountService,
            Clock clock) {
        this.progressRepository = progressRepository;
        this.questionRepository = questionRepository;
        this.chapterRepository = chapterRepository;
        this.courseRepository = courseRepository;
        this.goalRepository = goalRepository;
        this.accountService = accountService;
        this.clock = clock;
    }

    // The progress view uses aggregates rather than loading every question.
    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public ProgressSummary summary(int userId) {
        LocalDate today = LocalDate.now(clock);
        int answered = questionRepository.countByChapterCourseUserIdAndStatusIn(userId, ANSWERED);
        return new ProgressSummary(
                progressRepository.findTotalXp(userId),
                DashboardService.calculateStreak(
                        DashboardService.activityDates(userId, progressRepository, clock), today),
                answered,
                questionRepository.countByChapterCourseUserIdAndStatus(userId, "COMPLETED"),
                chapterRepository.countByCourseUserIdAndStatus(userId, "COMPLETED"),
                courseRepository.countByUserId(userId),
                estimateTime(userId, answered),
                recentXp(userId, today));
    }

    @PreAuthorize("isAuthenticated()")
    public List<LeaderboardEntry> leaderboard() {
        return progressRepository.leaderboard(PageRequest.of(0, 20));
    }

    // Progress for most goals is measured from the saved baseline.
    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public List<GoalResponse> goals(int userId) {
        List<GoalResponse> goalResponses = new ArrayList<>();
        for (UserGoal goal :
                goalRepository.findByUserIdAndActiveTrueOrderByCreatedAtAscIdAsc(userId)) {
            long current = metric(userId, goal.getType());
            if (!"STREAK".equals(goal.getType())) {
                current = Math.max(0, current - goal.getStartValue());
            }
            goalResponses.add(
                    new GoalResponse(
                            goal.getId(),
                            goal.getName(),
                            goal.getType(),
                            goal.getTarget(),
                            goal.getStartValue(),
                            current));
        }
        return goalResponses;
    }

    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public void addGoal(int userId, GoalRequest goalRequest) {
        accountService.lockActiveAccount(userId);
        goalRepository.save(
                new UserGoal(
                        userId,
                        goalRequest.name().strip(),
                        goalRequest.type(),
                        goalRequest.target(),
                        baseline(userId, goalRequest.type())));
    }

    // Keeping the same metric preserves the goal's original baseline.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public void updateGoal(int userId, int id, GoalRequest goalRequest) {
        accountService.lockActiveAccount(userId);
        UserGoal existing = findActiveGoal(userId, id);
        int startValue =
                existing.getType().equals(goalRequest.type())
                        ? existing.getStartValue()
                        : baseline(userId, goalRequest.type());
        existing.update(
                goalRequest.name().strip(), goalRequest.type(), goalRequest.target(), startValue);
    }

    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public void removeGoal(int userId, int id) {
        accountService.lockActiveAccount(userId);
        findActiveGoal(userId, id).deactivate();
    }

    private UserGoal findActiveGoal(int userId, int id) {
        return goalRepository
                .findByUserIdAndIdAndActiveTrue(userId, id)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Goal unavailable."));
    }

    // A streak tracks calendar activity without an accumulated starting value.
    private int baseline(int userId, String type) {
        long current = "STREAK".equals(type) ? 0 : metric(userId, type);
        return (int) Math.min(Integer.MAX_VALUE, current);
    }

    private long metric(int userId, String type) {
        LocalDate today = LocalDate.now(clock);
        return switch (type) {
            case "QUESTIONS" ->
                    questionRepository.countByChapterCourseUserIdAndStatusIn(userId, ANSWERED);
            case "XP" -> progressRepository.findTotalXp(userId);
            case "CHAPTERS" ->
                    chapterRepository.countCompletedSince(
                            userId, utcStart(today.withDayOfMonth(1)));
            case "TIME" ->
                    estimateTime(
                            userId,
                            questionRepository.countByChapterCourseUserIdAndStatusIn(
                                    userId, ANSWERED));
            case "COURSES" -> courseRepository.countByUserId(userId);
            case "STREAK" ->
                    DashboardService.calculateStreak(
                            DashboardService.activityDates(userId, progressRepository, clock),
                            today);
            default -> 0;
        };
    }

    // The minutes shown are an estimate from recorded activity.
    private long estimateTime(int userId, int answered) {
        return answered * 2L + progressRepository.countByUserIdAndXpGreaterThan(userId, 0) * 15L;
    }

    // Fills days with no events so the chart keeps a continuous date range.
    private List<DailyXp> recentXp(int userId, LocalDate today) {
        LocalDate firstDay = today.minusDays(6);
        Map<LocalDate, Long> totals = new LinkedHashMap<>();
        for (int day = 0; day < 7; day++) {
            totals.put(firstDay.plusDays(day), 0L);
        }
        for (ProgressEvent event :
                progressRepository.findRecentEvents(userId, utcStart(firstDay))) {
            LocalDate localDate =
                    event.getLastUpdated()
                            .atOffset(ZoneOffset.UTC)
                            .atZoneSameInstant(clock.getZone())
                            .toLocalDate();
            totals.computeIfPresent(localDate, (date, xp) -> xp + event.getXp());
        }
        List<DailyXp> recentDailyXp = new ArrayList<>();
        totals.forEach((date, xp) -> recentDailyXp.add(new DailyXp(date.toString(), xp)));
        return recentDailyXp;
    }

    private LocalDateTime utcStart(LocalDate day) {
        return LocalDateTime.ofInstant(
                day.atStartOfDay(clock.getZone()).toInstant(), ZoneOffset.UTC);
    }
}
