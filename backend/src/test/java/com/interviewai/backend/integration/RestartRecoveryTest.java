package com.interviewai.backend.integration;

import com.interviewai.backend.InterviewAiApplication;
import com.interviewai.backend.dto.request.RegisterRequest;
import com.interviewai.backend.fixture.ProviderFixtures;
import com.interviewai.backend.repository.CourseJobRepository;
import com.interviewai.backend.repository.PracticeRepository;
import com.interviewai.backend.service.AccountService;
import com.interviewai.backend.service.ProfileService;
import com.interviewai.backend.security.AccountDetailsService;
import com.interviewai.backend.security.JwtService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Checks how persisted work is recovered when the backend starts again.
class RestartRecoveryTest {

    // Queued tasks should continue and interrupted work should become retryable.
    @Test
    @Timeout(90)
    void restartedBackendRecoversQueuedAndRunningWork() throws Exception {
        HttpServer fixture = ProviderFixtures.start(0);
        String origin = "http://127.0.0.1:" + fixture.getAddress().getPort();
        String username = "restart-" + UUID.randomUUID();
        JdbcTemplate jdbcTemplate;
        int userId;
        String activeToken;
        try (HttpClient httpClient = HttpClient.newHttpClient()) {
            try (ConfigurableApplicationContext first = start(origin)) {
                RegisterRequest registerRequest = new RegisterRequest();
                registerRequest.setUsername(username);
                registerRequest.setPassword("synthetic-restart-password");
                userId = first.getBean(AccountService.class).register(registerRequest).getId();
                var initialAccountPrincipal =
                        first.getBean(AccountDetailsService.class).loadUserByUsername(username);
                JwtService jwtService = first.getBean(JwtService.class);
                activeToken = jwtService.issue(initialAccountPrincipal).getTokenValue();
                Environment configuration = first.getEnvironment();
                jdbcTemplate =
                        new JdbcTemplate(
                                new DriverManagerDataSource(
                                        configuration.getProperty("spring.datasource.url"),
                                        configuration.getProperty("spring.datasource.username"),
                                        configuration.getProperty("spring.datasource.password")));
            }
            // These rows represent work saved immediately before the previous process stopped.
            long runningJob = addJob(jdbcTemplate, userId, "RUNNING");
            long queuedJob = addJob(jdbcTemplate, userId, "QUEUED");
            jdbcTemplate.update(
                    "INSERT INTO generated_courses (user_id, course_title, status) VALUES (?, 'Recovery', 'ACTIVE')",
                    userId);
            int course =
                    jdbcTemplate.queryForObject(
                            "SELECT id FROM generated_courses WHERE user_id = ?",
                            Integer.class,
                            userId);
            jdbcTemplate.update(
                    "INSERT INTO chapters (course_id, chapter_number, name) VALUES (?, 1, 'Recovery')",
                    course);
            int chapter =
                    jdbcTemplate.queryForObject(
                            "SELECT id FROM chapters WHERE course_id = ?", Integer.class, course);
            jdbcTemplate.update(
                    """
                    INSERT INTO questions (chapter_id, question, question_type, correct_answer)
                    VALUES (?, 'A synthetic question?', 'SHORT_ANSWER', 'mostly correct')
                    """,
                    chapter);
            int question =
                    jdbcTemplate.queryForObject(
                            "SELECT id FROM questions WHERE chapter_id = ?",
                            Integer.class,
                            chapter);
            long runningAttempt = addAttempt(jdbcTemplate, userId, question, "RUNNING");
            long queuedAttempt = addAttempt(jdbcTemplate, userId, question, "QUEUED");
            try (ConfigurableApplicationContext restarted = start(origin)) {
                assertEquals(
                        200,
                        httpClient
                                .send(
                                        request(restarted, "/me", activeToken).GET().build(),
                                        HttpResponse.BodyHandlers.discarding())
                                .statusCode());
                CourseJobRepository courseJobRepository =
                        restarted.getBean(CourseJobRepository.class);
                PracticeRepository practiceRepository = restarted.getBean(PracticeRepository.class);
                assertEquals(
                        "INTERRUPTED",
                        courseJobRepository
                                .findByUserIdAndId(userId, runningJob)
                                .orElseThrow()
                                .getStatus());
                assertEquals(
                        "FAILED",
                        practiceRepository
                                .findByUserIdAndId(userId, runningAttempt)
                                .orElseThrow()
                                .getStatus());
                boolean finished = false;
                for (int check = 0; check < 100; check++) {
                    finished =
                            courseJobRepository
                                            .findByUserIdAndId(userId, queuedJob)
                                            .orElseThrow()
                                            .getStatus()
                                            .equals("SUCCEEDED")
                                    && practiceRepository
                                            .findByUserIdAndId(userId, queuedAttempt)
                                            .orElseThrow()
                                            .getStatus()
                                            .equals("GRADED");
                    if (finished) {
                        break;
                    }
                    Thread.sleep(100);
                }
                assertTrue(finished, "Saved queued work did not finish after restart.");
                assertEquals(
                        10,
                        practiceRepository
                                .findByUserIdAndId(userId, queuedAttempt)
                                .orElseThrow()
                                .getXpAwarded());
                assertEquals(
                        3,
                        jdbcTemplate.queryForObject(
                                "SELECT COUNT(*) FROM generated_courses WHERE user_id = ?",
                                Integer.class,
                                userId));
                assertEquals(
                        "mostly correct",
                        practiceRepository
                                .findByUserIdAndId(userId, runningAttempt)
                                .orElseThrow()
                                .getAnswer());
                var restartedAccountPrincipal =
                        restarted.getBean(AccountDetailsService.class).loadUserByUsername(username);
                SecurityContextHolder.getContext()
                        .setAuthentication(
                                UsernamePasswordAuthenticationToken.authenticated(
                                        restartedAccountPrincipal,
                                        null,
                                        restartedAccountPrincipal.getAuthorities()));
                try {
                    restarted
                            .getBean(ProfileService.class)
                            .deleteAccount(userId, "synthetic-restart-password");
                } finally {
                    SecurityContextHolder.clearContext();
                }
            }
        } finally {
            fixture.stop(0);
        }
    }

    private HttpRequest.Builder request(
            ConfigurableApplicationContext app, String path, String token) {
        String port = app.getEnvironment().getRequiredProperty("local.server.port");
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .header("Authorization", "Bearer " + token);
    }

    // Create each application context against the configured test database.
    private ConfigurableApplicationContext start(String providerOrigin) {
        return new SpringApplicationBuilder(InterviewAiApplication.class)
                .run(
                        "--spring.profiles.active=test", "--server.port=0",
                        "--interviewai.gemini.key=synthetic-fixture-key",
                                "--interviewai.gemini.url=" + providerOrigin + "/generate",
                        "--interviewai.openrouter.key=synthetic-fixture-key",
                                "--interviewai.openrouter.url=" + providerOrigin + "/grade");
    }

    // Seed job states directly so the test controls what existed before the restart.
    private long addJob(JdbcTemplate jdbcTemplate, int userId, String status) {
        String request = UUID.randomUUID().toString();
        jdbcTemplate.update(
                """
                INSERT INTO course_generation_jobs (user_id, request_id, status, interview_type, language, timeline, context)
                VALUES (?, ?, ?, 'JOB', 'ENGLISH', 'LATER', 'Synthetic interview')
                """,
                userId,
                request,
                status);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM course_generation_jobs WHERE user_id = ? AND request_id = ?",
                Long.class,
                userId,
                request);
    }

    // Seed attempts to exercise recovery independently of initial HTTP submission.
    private long addAttempt(JdbcTemplate jdbcTemplate, int userId, int questionId, String status) {
        String request = UUID.randomUUID().toString();
        jdbcTemplate.update(
                """
                INSERT INTO practice_attempts (user_id, question_id, request_id, mode, answer, status)
                VALUES (?, ?, ?, 'LESSON', 'mostly correct', ?)
                """,
                userId,
                questionId,
                request,
                status);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM practice_attempts WHERE user_id = ? AND request_id = ?",
                Long.class,
                userId,
                request);
    }
}
