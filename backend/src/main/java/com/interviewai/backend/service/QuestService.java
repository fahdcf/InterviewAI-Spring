package com.interviewai.backend.service;

import com.interviewai.backend.dto.response.QuestResponse;
import com.interviewai.backend.dto.response.QuestClaim;
import com.interviewai.backend.model.entity.Course;
import com.interviewai.backend.repository.CourseRepository;
import com.interviewai.backend.model.entity.ProgressEvent;
import com.interviewai.backend.model.entity.QuestClaimRecord;
import com.interviewai.backend.model.entity.UserAccount;
import com.interviewai.backend.repository.ChapterRepository;
import com.interviewai.backend.repository.ProgressRepository;
import com.interviewai.backend.repository.QuestionRepository;
import com.interviewai.backend.repository.QuestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;

// Determines daily and monthly quest eligibility and awards rewards.
@Service
public class QuestService {

    private final QuestRepository questRepository;
    private final QuestionRepository questionRepository;
    private final ChapterRepository chapterRepository;
    private final CourseRepository courseRepository;
    private final ProgressRepository progressRepository;
    private final AccountService accountService;
    private final Clock clock;

    public QuestService(
            QuestRepository questRepository,
            QuestionRepository questionRepository,
            ChapterRepository chapterRepository,
            CourseRepository courseRepository,
            ProgressRepository progressRepository,
            AccountService accountService,
            Clock clock) {
        this.questRepository = questRepository;
        this.questionRepository = questionRepository;
        this.chapterRepository = chapterRepository;
        this.courseRepository = courseRepository;
        this.progressRepository = progressRepository;
        this.accountService = accountService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public List<QuestResponse> list(int userId) {
        LocalDate today = LocalDate.now(clock);
        UserAccount user = accountService.findActiveAccount(userId);
        return List.of(daily(user, today), monthly(user, today));
    }

    // Lock the candidate while checking previous claims and granting the reward.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public QuestClaim claim(int userId, String type, String requestId) {
        if (!"daily".equals(type) && !"monthly".equals(type)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Quest unavailable.");
        }
        UserAccount user = accountService.lockActiveAccount(userId);
        QuestClaimRecord previous =
                questRepository.findByUserIdAndRequestId(userId, requestId).orElse(null);
        if (previous != null) {
            if (!previous.getType().equals(type)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "This request ID belongs to another quest.");
            }
            return new QuestClaim(previous.getType(), previous.getXpAwarded());
        }
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate today = LocalDate.now(clock);
        QuestResponse questResponse =
                "daily".equals(type) ? daily(user, today) : monthly(user, today);
        if (!questResponse.available()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "This reward is not ready to claim.");
        }
        List<Course> available = courseRepository.findAvailableCourses(userId);
        if (available.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "You need an active course to receive XP.");
        }
        if ("daily".equals(type)) {
            user.resetDailyQuest(today, now);
        } else {
            user.claimMonthlyQuest(today);
        }

        // Commit the XP award and the claim record together so a retry cannot award XP twice.
        progressRepository.save(
                new ProgressEvent(userId, available.getFirst().getId(), questResponse.reward()));
        questRepository.save(new QuestClaimRecord(userId, requestId, type, questResponse.reward()));
        return new QuestClaim(type, questResponse.reward());
    }

    // A daily claim starts a new cycle from its recorded timestamp.
    private QuestResponse daily(UserAccount user, LocalDate today) {
        LocalDateTime start = utcStart(today).minusSeconds(1);
        LocalDateTime lastReset = user.getDailyQuestLastReset();
        if (lastReset != null && lastReset.isAfter(start)) {
            start = lastReset;
        }
        int answered =
                questionRepository.countUpdatedSince(
                        user.getId(), List.of("COMPLETED", "INCORRECT", "IN_PROGRESS"), start);
        return new QuestResponse(
                "daily",
                answered,
                20,
                900,
                false,
                answered >= 20,
                today.plusDays(1).atStartOfDay(clock.getZone()).toOffsetDateTime().toString());
    }

    // The current month and the last claim determine whether the reward is available.
    private QuestResponse monthly(UserAccount user, LocalDate today) {
        YearMonth month = YearMonth.from(today);
        LocalDate claimedDate = user.getLastMonthlyQuestClaim();
        boolean claimed = claimedDate != null && month.equals(YearMonth.from(claimedDate));
        int completed =
                chapterRepository.countCompletedSince(user.getId(), utcStart(month.atDay(1)));
        return new QuestResponse(
                "monthly",
                completed,
                12,
                30000,
                claimed,
                !claimed && completed >= 12,
                month.plusMonths(1)
                        .atDay(1)
                        .atStartOfDay(clock.getZone())
                        .toOffsetDateTime()
                        .toString());
    }

    private LocalDateTime utcStart(LocalDate day) {
        return LocalDateTime.ofInstant(
                day.atStartOfDay(clock.getZone()).toInstant(), ZoneOffset.UTC);
    }
}
