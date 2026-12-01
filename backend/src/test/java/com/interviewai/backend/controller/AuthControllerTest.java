package com.interviewai.backend.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewai.backend.fixture.ProviderFixtures;
import com.interviewai.backend.integration.ai.AnswerGrade;

import com.interviewai.backend.model.entity.AnswerAttempt;
import com.interviewai.backend.repository.PracticeRepository;
import com.interviewai.backend.service.PracticeService;
import com.interviewai.backend.service.PracticeWorkerAccess;
import com.interviewai.backend.security.AccountDetailsService;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.AccountService;
import com.interviewai.backend.service.AdminService;
import com.interviewai.backend.service.DashboardService;
import com.interviewai.backend.integration.ai.GeneratedChapter;
import com.interviewai.backend.integration.ai.GeneratedCourse;
import com.interviewai.backend.integration.ai.GeneratedQuestion;
import com.interviewai.backend.service.SaveGeneratedCourses;
import org.springframework.dao.DataIntegrityViolationException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Exercises authenticated API behavior against a running backend and local provider fixtures.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@DirtiesContext
class AuthControllerTest {

    private static final String PASSWORD = "synthetic-test-password";
    private static HttpServer provider;

    // The external AI calls are directed to a deterministic local server.
    @DynamicPropertySource
    static void configureProvider(DynamicPropertyRegistry registry) throws Exception {
        provider = ProviderFixtures.start(0);
        registry.add("interviewai.gemini.key", () -> "test-key");
        registry.add(
                "interviewai.gemini.url",
                () -> "http://127.0.0.1:" + provider.getAddress().getPort() + "/generate");
        registry.add("interviewai.openrouter.key", () -> "test-key");
        registry.add(
                "interviewai.openrouter.url",
                () -> "http://127.0.0.1:" + provider.getAddress().getPort() + "/grade");
    }

    @AfterAll
    static void stopProvider() {
        if (provider != null) {
            provider.stop(0);
        }
    }

    @LocalServerPort private int port;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private SaveGeneratedCourses saveGeneratedCourses;
    @Autowired private PracticeService practiceService;
    @Autowired private PracticeRepository practiceRepository;
    @Autowired private AccountDetailsService accountDetailsService;
    @Autowired private AccountService accountService;
    @Autowired private AdminService adminService;
    @Autowired private DashboardService dashboardService;
    @Autowired private MockMvc mockMvc;

    private String accessToken;
    private HttpClient httpClient;
    private String username;

    @BeforeEach
    void createClient() {
        httpClient = HttpClient.newHttpClient();
        username = "candidate-" + UUID.randomUUID();
    }

    @AfterEach
    void closeClient() {
        SecurityContextHolder.clearContext();
        httpClient.close();
    }

    @Test
    void candidateCanRegisterSignInByEmailAndLocalLogoutLeavesCopiedTokenValid() throws Exception {
        assertEquals(401, get("/me").statusCode());
        String email = username + "@example.com";
        HttpResponse<String> registration = post("/auth/register", registration(email));
        assertEquals(201, registration.statusCode(), registration.body());
        assertTrue(registration.headers().allValues("Set-Cookie").isEmpty());
        assertEquals(
                "CANDIDATE",
                objectMapper.readTree(registration.body()).path("roles").get(0).asText());
        assertTrue(hashFor(username).startsWith("$2a$"));

        HttpResponse<String> login = login(email, PASSWORD);
        assertEquals(200, login.statusCode(), login.body());
        JsonNode credentials = objectMapper.readTree(login.body());
        assertEquals("Bearer", credentials.path("tokenType").asText());
        assertTrue(
                java.time.Instant.parse(credentials.path("expiresAt").asText())
                        .isAfter(java.time.Instant.now()));
        assertFalse(accessToken.isBlank());
        assertEquals(username, credentials.path("account").path("username").asText());
        assertFalse(credentials.path("account").path("administrator").asBoolean());
        assertFalse(credentials.path("account").has("passwordHash"));
        assertTrue(login.headers().allValues("Set-Cookie").isEmpty());
        assertEquals("no-store", login.headers().firstValue("Cache-Control").orElseThrow());

        HttpResponse<String> current = get("/me");
        assertEquals(200, current.statusCode());
        assertTrue(current.headers().allValues("Set-Cookie").isEmpty());
        JsonNode emptyDashboard = objectMapper.readTree(get("/dashboard").body());
        assertTrue(emptyDashboard.path("courses").isEmpty());
        assertTrue(emptyDashboard.path("activeChapterId").isNull());
        assertEquals(403, get("/admin/users").statusCode());
        assertEquals(403, get("/admin/courses").statusCode());
        assertEquals(403, get("/admin/overview").statusCode());
        assertEquals(403, get("/admin/users/roles").statusCode());

        String copiedToken = accessToken;
        accessToken = null;
        assertEquals(401, get("/me").statusCode());
        accessToken = copiedToken;
        assertEquals(404, post("/auth/logout", Map.of()).statusCode());
        assertEquals(200, get("/me").statusCode());
    }

    // Two separate sessions must only see their own course and answer data.
    @Test
    void simultaneousUsersKeepIndependentTokensAndOwnedResources() throws Exception {
        int firstUser = registerAndSignIn();
        int firstCourse = insertCourse(firstUser, "First private course");
        int firstChapter = insertChapter(firstCourse, "First chapter");
        int firstQuestion = addQuestion(firstChapter, "First private question?", "MULTIPLE_CHOICE");
        try (HttpClient secondHttpClient = HttpClient.newHttpClient()) {
            String secondName = "second-" + UUID.randomUUID();
            assertEquals(
                    201,
                    secondHttpClient
                            .send(
                                    writeRequest(
                                            "POST",
                                            "/auth/register",
                                            Map.of("username", secondName, "password", PASSWORD),
                                            null),
                                    HttpResponse.BodyHandlers.ofString())
                            .statusCode());
            HttpResponse<String> signedIn =
                    secondHttpClient.send(
                            writeRequest(
                                    "POST",
                                    "/auth/login",
                                    Map.of("identifier", secondName, "password", PASSWORD),
                                    null),
                            HttpResponse.BodyHandlers.ofString());
            assertEquals(200, signedIn.statusCode(), signedIn.body());
            JsonNode secondLogin = objectMapper.readTree(signedIn.body());
            int secondUser = secondLogin.path("account").path("id").asInt();
            String secondToken = secondLogin.path("accessToken").asText();
            int secondCourse = insertCourse(secondUser, "Second private course");
            int secondChapter = insertChapter(secondCourse, "Second chapter");
            int secondQuestion =
                    addQuestion(secondChapter, "Second private question?", "MULTIPLE_CHOICE");
            assertEquals(
                    404,
                    secondHttpClient
                            .send(
                                    request("/chapters/" + firstChapter + "/questions", secondToken)
                                            .GET()
                                            .build(),
                                    HttpResponse.BodyHandlers.ofString())
                            .statusCode());
            assertEquals(404, get("/chapters/" + secondChapter + "/questions").statusCode());
            assertEquals(200, get("/courses/" + firstCourse + "/review").statusCode());
            assertEquals(404, get("/courses/" + secondCourse + "/review").statusCode());
            assertEquals(
                    404,
                    post(
                                    "/questions/" + secondQuestion + "/attempts",
                                    Map.of(
                                            "mode",
                                            "LESSON",
                                            "answer",
                                            "Expected",
                                            "requestId",
                                            UUID.randomUUID().toString()))
                            .statusCode());
            CompletableFuture<HttpResponse<String>> firstAnswer =
                    httpClient.sendAsync(
                            writeRequest(
                                    "POST",
                                    "/questions/" + firstQuestion + "/attempts",
                                    Map.of(
                                            "mode",
                                            "LESSON",
                                            "answer",
                                            "Expected",
                                            "requestId",
                                            UUID.randomUUID().toString()),
                                    accessToken),
                            HttpResponse.BodyHandlers.ofString());
            HttpResponse<String> secondAnswer =
                    secondHttpClient.send(
                            writeRequest(
                                    "POST",
                                    "/questions/" + secondQuestion + "/attempts",
                                    Map.of(
                                            "mode",
                                            "LESSON",
                                            "answer",
                                            "Expected",
                                            "requestId",
                                            UUID.randomUUID().toString()),
                                    secondToken),
                            HttpResponse.BodyHandlers.ofString());
            assertEquals(200, firstAnswer.get(5, TimeUnit.SECONDS).statusCode());
            assertEquals(200, secondAnswer.statusCode(), secondAnswer.body());
            long secondAttemptId = objectMapper.readTree(secondAnswer.body()).path("id").asLong();
            assertEquals(404, get("/attempts/" + secondAttemptId).statusCode());
            assertEquals(
                    404,
                    post(
                                    "/questions/" + firstQuestion + "/explanations",
                                    Map.of("attemptId", Long.toString(secondAttemptId)))
                            .statusCode());
            jdbcTemplate.update(
                    "INSERT INTO user_goals (user_id, goal_name, goal_type, target_value, start_value)"
                            + " VALUES (?, 'Private goal', 'XP', 10, 0)",
                    secondUser);
            int secondGoalId =
                    jdbcTemplate.queryForObject(
                            "SELECT id FROM user_goals WHERE user_id = ?",
                            Integer.class,
                            secondUser);
            Map<String, String> goalRequest =
                    Map.of("name", "Changed", "type", "XP", "target", "20");
            assertEquals(404, write("PATCH", "/goals/" + secondGoalId, goalRequest).statusCode());
            assertEquals(404, write("DELETE", "/goals/" + secondGoalId, Map.of()).statusCode());
            jdbcTemplate.update(
                    """
                    INSERT INTO course_generation_jobs
                        (user_id, request_id, status, interview_type, language, timeline, context)
                    VALUES (?, ?, 'FAILED', 'JOB', 'ENGLISH', 'LATER', 'Synthetic interview')
                    """,
                    secondUser,
                    UUID.randomUUID().toString());
            long secondJobId =
                    jdbcTemplate.queryForObject(
                            "SELECT id FROM course_generation_jobs WHERE user_id = ?",
                            Long.class,
                            secondUser);
            assertEquals(404, get("/course-jobs/" + secondJobId).statusCode());
            assertEquals(
                    404,
                    post(
                                    "/course-jobs/" + secondJobId + "/retry",
                                    Map.of("requestId", UUID.randomUUID().toString()))
                            .statusCode());
            assertEquals(
                    10, objectMapper.readTree(get("/progress").body()).path("totalXp").asInt());
            assertEquals(
                    10,
                    objectMapper
                            .readTree(
                                    secondHttpClient
                                            .send(
                                                    request("/progress", secondToken).GET().build(),
                                                    HttpResponse.BodyHandlers.ofString())
                                            .body())
                            .path("totalXp")
                            .asInt());
            assertEquals(firstUser, objectMapper.readTree(get("/me").body()).path("id").asInt());
        }
    }

    @Test
    void publicRegistrationNeedsNoTokenAndRejectsDuplicates() throws Exception {
        String email = username + "@example.com";
        HttpResponse<String> created = post("/auth/register", registration(email));
        assertEquals(201, created.statusCode(), created.body());
        assertEquals(409, post("/auth/register", registration("")).statusCode());
        Map<String, String> duplicateEmail =
                Map.of("username", username + "-other", "email", email, "password", PASSWORD);
        assertEquals(409, post("/auth/register", duplicateEmail).statusCode());
        assertEquals(
                400,
                post("/auth/register", Map.of("username", "", "password", PASSWORD)).statusCode());
    }

    @Test
    void badPasswordAndSuspendedAccountsAreRejected() throws Exception {
        HttpResponse<String> created = post("/auth/register", registration(""));
        assertEquals(201, created.statusCode(), created.body());
        assertEquals(401, login(username, "wrong password").statusCode());
        assertEquals(200, login(username, PASSWORD).statusCode());

        jdbcTemplate.update("UPDATE users SET is_active = FALSE WHERE username = ?", username);
        assertEquals(401, get("/me").statusCode());
        assertEquals(401, login(username, PASSWORD).statusCode());
    }

    @Test
    void legacyHashIsUpgradedOnlyAfterSuccessfulLogin() throws Exception {
        byte[] digest =
                MessageDigest.getInstance("SHA-256")
                        .digest(PASSWORD.getBytes(StandardCharsets.UTF_8));
        String legacyHash = HexFormat.of().formatHex(digest);
        jdbcTemplate.update(
                "INSERT INTO users (username, password_hash) VALUES (?, ?)", username, legacyHash);

        assertEquals(401, login(username, "wrong password").statusCode());
        assertEquals(legacyHash, hashFor(username));
        assertEquals(200, login(username, PASSWORD).statusCode());
        assertTrue(new BCryptPasswordEncoder().matches(PASSWORD, hashFor(username)));
    }

    @Test
    void migratedAdminRoleIsReturnedAfterLogin() throws Exception {
        HttpResponse<String> created = post("/auth/register", registration(""));
        assertEquals(201, created.statusCode(), created.body());
        int userId = objectMapper.readTree(created.body()).path("id").asInt();

        jdbcTemplate.update(
                """
                INSERT INTO user_roles (user_id, role_id)
                SELECT ?, id FROM roles WHERE name = 'SUPER_ADMIN'
                """,
                userId);
        HttpResponse<String> login = login(username, PASSWORD);
        assertEquals(200, login.statusCode(), login.body());
        assertEquals(
                "SUPER_ADMIN",
                objectMapper.readTree(login.body()).path("account").path("roles").get(1).asText());
        assertTrue(
                objectMapper
                        .readTree(login.body())
                        .path("account")
                        .path("administrator")
                        .asBoolean());
    }

    @Test
    void accountWithManageUsersPermissionGetsTheLegacyAdminRoutingFlag() throws Exception {
        HttpResponse<String> created = post("/auth/register", registration(""));
        assertEquals(201, created.statusCode(), created.body());
        int userId = objectMapper.readTree(created.body()).path("id").asInt();
        String role = "manager-" + UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO roles (name) VALUES (?)", role);
        jdbcTemplate.update(
                """
                INSERT INTO role_permissions (role_id, permission_id)
                SELECT r.id, p.id FROM roles r CROSS JOIN permissions p
                WHERE r.name = ? AND p.name = 'manage_users'
                """,
                role);
        jdbcTemplate.update(
                "INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = ?",
                userId,
                role);

        HttpResponse<String> login = login(username, PASSWORD);
        assertEquals(200, login.statusCode(), login.body());
        assertTrue(
                objectMapper
                        .readTree(login.body())
                        .path("account")
                        .path("administrator")
                        .asBoolean());
        assertEquals(403, get("/admin/courses").statusCode());
    }

    private HttpResponse<String> login(String identifier, String password) throws Exception {
        HttpResponse<String> response =
                httpClient.send(
                        writeRequest(
                                "POST",
                                "/auth/login",
                                Map.of("identifier", identifier, "password", password),
                                null),
                        HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 200) {
            accessToken = objectMapper.readTree(response.body()).path("accessToken").asText();
        }
        return response;
    }

    @Test
    void onboardingSavesPreferencesAndOnlyKeepsTheSignedInUsersCvText() throws Exception {
        assertEquals(401, get("/me/onboarding").statusCode());
        assertEquals(201, post("/auth/register", registration("")).statusCode());
        assertEquals(200, login(username, PASSWORD).statusCode());
        assertEquals(204, get("/me/onboarding").statusCode());

        String preferences =
                """
                {"interviewType":"JOB","language":"ENGLISH","timeline":"THIS_WEEK",
                 "context":"Software developer","description":"Backend interview"}
                """;
        HttpResponse<String> saved = savePreferences(preferences, null);
        assertEquals(200, saved.statusCode(), saved.body());
        assertFalse(objectMapper.readTree(saved.body()).path("hasCv").asBoolean());
        assertEquals(
                "Backend interview",
                objectMapper.readTree(get("/me/onboarding").body()).path("description").asText());

        java.io.ByteArrayOutputStream cv = new java.io.ByteArrayOutputStream();
        try (org.apache.poi.xwpf.usermodel.XWPFDocument document =
                new org.apache.poi.xwpf.usermodel.XWPFDocument()) {
            document.createParagraph()
                    .createRun()
                    .setText("Synthetic resume for integration testing.");
            document.write(cv);
        }
        HttpResponse<String> uploaded = savePreferences(preferences, cv.toByteArray());
        assertEquals(200, uploaded.statusCode(), uploaded.body());
        assertTrue(objectMapper.readTree(uploaded.body()).path("hasCv").asBoolean());
        assertFalse(uploaded.body().contains("Synthetic resume"));
        assertEquals(
                400,
                savePreferences(preferences, "invalid".getBytes(StandardCharsets.UTF_8))
                        .statusCode());
        assertTrue(objectMapper.readTree(get("/me/onboarding").body()).path("hasCv").asBoolean());

        String remove = preferences.strip().replace("}", ",\"removeCv\":true}");
        assertEquals(200, savePreferences(remove, null).statusCode());
        assertFalse(objectMapper.readTree(get("/me/onboarding").body()).path("hasCv").asBoolean());
    }

    private HttpResponse<String> savePreferences(String preferences, byte[] cv) throws Exception {
        String boundary = "interviewai-test";
        java.util.List<byte[]> parts = new java.util.ArrayList<>();
        parts.add(
                ("--"
                                + boundary
                                + "\r\nContent-Disposition: form-data; name=\"preferences\"\r\n"
                                + "Content-Type: application/json\r\n\r\n"
                                + preferences)
                        .getBytes(StandardCharsets.UTF_8));
        if (cv != null) {
            parts.add(
                    ("\r\n--"
                                    + boundary
                                    + "\r\nContent-Disposition: form-data; name=\"cv\"; filename=\"cv.docx\""
                                    + "\r\nContent-Type: application/octet-stream\r\n\r\n")
                            .getBytes(StandardCharsets.UTF_8));
            parts.add(cv);
        }
        parts.add(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest request =
                request("/me/onboarding", accessToken)
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArrays(parts))
                        .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    // A database failure while saving the pair must roll back the candidate's selection too.
    @Test
    void failedNestedCourseInsertRollsBackBothCoursesAndNavigation() throws Exception {
        int userId = registerAndSignIn();
        GeneratedQuestion validQuestion =
                new GeneratedQuestion(
                        "A question?",
                        "MULTIPLE_CHOICE",
                        "Expected",
                        "Explanation",
                        List.of("Expected", "Other"));
        GeneratedQuestion invalidQuestion =
                new GeneratedQuestion(
                        "Another question?",
                        "MULTIPLE_CHOICE",
                        "Expected",
                        "Explanation",
                        List.of("x".repeat(300)));
        GeneratedCourse technical =
                new GeneratedCourse(
                        "Technical",
                        List.of(
                                new GeneratedChapter(
                                        1, "Chapter", "Topics", List.of(validQuestion))));
        GeneratedCourse softSkills =
                new GeneratedCourse(
                        "Soft skills",
                        List.of(
                                new GeneratedChapter(
                                        1, "Chapter", "Topics", List.of(invalidQuestion))));
        assertThrows(
                DataIntegrityViolationException.class,
                () -> saveGeneratedCourses.save(-1, userId, technical, softSkills));
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM generated_courses WHERE user_id = ?",
                        Integer.class,
                        userId));
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM interview_prep WHERE user_id = ?",
                        Integer.class,
                        userId));
        assertTrue(objectMapper.readTree(get("/courses").body()).isEmpty());
    }

    @Test
    void staleGenerationJobRollsBackThePairAndNavigation() throws Exception {
        int userId = registerAndSignIn();
        GeneratedQuestion question =
                new GeneratedQuestion(
                        "A question?",
                        "MULTIPLE_CHOICE",
                        "Expected",
                        "Explanation",
                        List.of("Expected", "Other"));
        GeneratedCourse course =
                new GeneratedCourse(
                        "Course",
                        List.of(new GeneratedChapter(1, "Chapter", "Topics", List.of(question))));

        assertThrows(
                IllegalStateException.class,
                () -> saveGeneratedCourses.save(-1, userId, course, course));

        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM generated_courses WHERE user_id = ?",
                        Integer.class,
                        userId));
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM interview_prep WHERE user_id = ?",
                        Integer.class,
                        userId));
        assertNull(
                jdbcTemplate.queryForObject(
                        "SELECT last_course_id FROM users WHERE id = ?", Integer.class, userId));
    }

    // Retrying the generation request must return the same job.
    @Test
    void generationSavesBothCoursesAndDeduplicatesRepeatedRequests() throws Exception {
        int userId = registerAndSignIn();
        saveGenerationInput("Software developer");
        Map<String, String> request = Map.of("requestId", UUID.randomUUID().toString());
        HttpResponse<String> accepted = post("/course-jobs", request);
        assertEquals(202, accepted.statusCode(), accepted.body());
        long jobId = objectMapper.readTree(accepted.body()).path("id").asLong();
        JsonNode duplicate = objectMapper.readTree(post("/course-jobs", request).body());
        assertEquals(jobId, duplicate.path("id").asLong());

        JsonNode result = awaitCourseJob(jobId);
        assertEquals("SUCCEEDED", result.path("status").asText(), result.toString());
        assertEquals(100, result.path("progress").asInt());
        assertEquals(2, objectMapper.readTree(get("/courses").body()).size());
        assertEquals(
                1,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM interview_prep WHERE user_id = ?",
                        Integer.class,
                        userId));
        assertEquals(
                960,
                jdbcTemplate.queryForObject(
                        """
                SELECT COUNT(*) FROM questions q JOIN chapters c ON c.id = q.chapter_id
                JOIN generated_courses g ON g.id = c.course_id WHERE g.user_id = ?
                """,
                        Integer.class,
                        userId));
        assertEquals(
                jobId,
                objectMapper.readTree(get("/course-jobs/latest").body()).path("id").asLong());

        int course = objectMapper.readTree(get("/courses").body()).get(0).path("id").asInt();
        int chapter =
                objectMapper
                        .readTree(get("/courses/" + course + "/chapters").body())
                        .get(0)
                        .path("id")
                        .asInt();
        assertEquals(204, saveLocation(course, chapter).statusCode());
        JsonNode questions =
                objectMapper.readTree(get("/chapters/" + chapter + "/questions").body());
        assertEquals(40, questions.size());
        int missedQuestion = questions.get(0).path("id").asInt();
        JsonNode incorrect =
                answer(missedQuestion, "LESSON", "Second", UUID.randomUUID().toString(), 200);
        assertEquals(0, incorrect.path("score").asInt());
        for (int index = 1; index < questions.size(); index++) {
            JsonNode question = questions.get(index);
            boolean multipleChoice = "MULTIPLE_CHOICE".equals(question.path("type").asText());
            int questionId = question.path("id").asInt();
            JsonNode answered =
                    answer(
                            questionId,
                            "LESSON",
                            multipleChoice ? "Example" : "mostly correct",
                            UUID.randomUUID().toString(),
                            multipleChoice ? 200 : 202);
            if (!multipleChoice) {
                answered = awaitAttempt(answered);
            }
            assertEquals(10, answered.path("xpAwarded").asInt());
        }
        JsonNode review = objectMapper.readTree(get("/chapters/" + chapter + "/review").body());
        assertEquals(1, review.size());
        assertEquals(missedQuestion, review.get(0).path("id").asInt());
        assertEquals(
                0,
                answer(missedQuestion, "REVIEW", "Example", UUID.randomUUID().toString(), 200)
                        .path("xpAwarded")
                        .asInt());
        JsonNode summary = objectMapper.readTree(get("/progress").body());
        assertEquals(390, summary.path("totalXp").asInt());
        assertEquals(1, summary.path("completedChapters").asInt());
        HttpResponse<String> nextPair =
                post("/course-jobs", Map.of("requestId", UUID.randomUUID().toString()));
        assertEquals(202, nextPair.statusCode(), nextPair.body());
        JsonNode secondPair =
                awaitCourseJob(objectMapper.readTree(nextPair.body()).path("id").asLong());
        assertEquals("SUCCEEDED", secondPair.path("status").asText(), secondPair.toString());
        assertEquals(4, objectMapper.readTree(get("/courses").body()).size());
        assertEquals(2, objectMapper.readTree(get("/dashboard").body()).path("pairs").size());
        accessToken = null;
        assertEquals(401, get("/progress").statusCode());
    }

    @Test
    void anInvalidSecondCourseLeavesNoPartialCourseAndCanBeRetried() throws Exception {
        registerAndSignIn();
        saveGenerationInput("FAIL_SOFT_SKILLS");
        Map<String, String> request = Map.of("requestId", UUID.randomUUID().toString());
        HttpResponse<String> accepted = post("/course-jobs", request);
        assertEquals(202, accepted.statusCode(), accepted.body());
        long jobId = objectMapper.readTree(accepted.body()).path("id").asLong();
        JsonNode failed = awaitCourseJob(jobId);
        assertEquals("FAILED", failed.path("status").asText(), failed.toString());
        assertTrue(objectMapper.readTree(get("/courses").body()).isEmpty());

        saveGenerationInput("Software developer");
        HttpResponse<String> retry =
                post(
                        "/course-jobs/" + jobId + "/retry",
                        Map.of("requestId", UUID.randomUUID().toString()));
        assertEquals(202, retry.statusCode(), retry.body());
        long retryId = objectMapper.readTree(retry.body()).path("id").asLong();
        assertEquals("SUCCEEDED", awaitCourseJob(retryId).path("status").asText());
    }

    private int registerAndSignIn() throws Exception {
        HttpResponse<String> registration = post("/auth/register", registration(""));
        assertEquals(201, registration.statusCode(), registration.body());
        assertEquals(200, login(username, PASSWORD).statusCode());
        return objectMapper.readTree(registration.body()).path("id").asInt();
    }

    @Test
    void incompleteChoicesAndUnavailableModelsLeaveNoPartialCourses() throws Exception {
        int userId = registerAndSignIn();
        for (String input : List.of("MISSING_CHOICES", "UNAVAILABLE_MODEL")) {
            saveGenerationInput(input);
            HttpResponse<String> started =
                    post("/course-jobs", Map.of("requestId", UUID.randomUUID().toString()));
            assertEquals(202, started.statusCode(), started.body());
            JsonNode failed =
                    awaitCourseJob(objectMapper.readTree(started.body()).path("id").asLong());
            assertEquals("FAILED", failed.path("status").asText(), failed.toString());
            assertEquals(
                    0,
                    jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM generated_courses WHERE user_id = ?",
                            Integer.class,
                            userId));
        }
    }

    private void saveGenerationInput(String context) throws Exception {
        String input =
                objectMapper.writeValueAsString(
                        Map.of(
                                "interviewType",
                                "JOB",
                                "language",
                                "ENGLISH",
                                "timeline",
                                "LATER",
                                "context",
                                context));
        HttpResponse<String> saved = savePreferences(input, null);
        assertEquals(200, saved.statusCode(), saved.body());
    }

    private JsonNode awaitCourseJob(long id) throws Exception {
        for (int attempt = 0; attempt < 100; attempt++) {
            HttpResponse<String> response = get("/course-jobs/" + id);
            assertEquals(200, response.statusCode(), response.body());
            JsonNode job = objectMapper.readTree(response.body());
            String status = job.path("status").asText();
            if (!"QUEUED".equals(status) && !"RUNNING".equals(status)) {
                return job;
            }
            Thread.sleep(200);
        }
        throw new AssertionError("Course generation did not finish.");
    }

    @Test
    void lessonAnswersAndReviewUpdateProgressAndPreventDuplicateXp() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Practice");
        int chapter = insertChapter(course, "Test questions");
        int first = addQuestion(chapter, "First?", "MULTIPLE_CHOICE");
        int second = addQuestion(chapter, "Second?", "MULTIPLE_CHOICE");
        JsonNode questions =
                objectMapper.readTree(get("/chapters/" + chapter + "/questions").body());
        assertFalse(questions.get(0).has("correctAnswer"));
        assertEquals(2, questions.size());

        String request = UUID.randomUUID().toString();
        JsonNode correct = answer(first, "LESSON", "Expected", request, 200);
        assertEquals(10, correct.path("xpAwarded").asInt());
        assertEquals(
                correct.path("id"), answer(first, "LESSON", "Expected", request, 200).path("id"));
        Map<String, String> explanationRequest = Map.of("attemptId", correct.path("id").asText());
        HttpResponse<String> explained =
                post("/questions/" + first + "/explanations", explanationRequest);
        assertEquals(200, explained.statusCode(), explained.body());
        assertEquals(
                "Sample explanation.",
                objectMapper.readTree(explained.body()).path("explanation").asText());
        assertEquals(
                404,
                post("/questions/" + second + "/explanations", explanationRequest).statusCode());
        assertEquals(
                0,
                answer(first, "LESSON", "Expected", UUID.randomUUID().toString(), 200)
                        .path("xpAwarded")
                        .asInt());
        JsonNode incorrect = answer(second, "LESSON", "Other", UUID.randomUUID().toString(), 200);
        assertEquals(0, incorrect.path("score").asInt());
        assertEquals(
                503,
                post(
                                "/questions/" + second + "/explanations",
                                Map.of("attemptId", incorrect.path("id").asText()))
                        .statusCode());
        assertEquals(1, objectMapper.readTree(get("/courses/" + course + "/review").body()).size());
        assertEquals(
                "COMPLETED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM chapters WHERE id = ?", String.class, chapter));
        assertEquals(
                "COMPLETED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM generated_courses WHERE id = ?", String.class, course));
        assertEquals(
                0,
                answer(second, "REVIEW", "Expected", UUID.randomUUID().toString(), 200)
                        .path("xpAwarded")
                        .asInt());
        assertTrue(objectMapper.readTree(get("/chapters/" + chapter + "/review").body()).isEmpty());
        assertEquals(10, objectMapper.readTree(get("/dashboard").body()).path("totalXp").asInt());
    }

    @Test
    void staleGradingResultRollsBackProgressWhenItsAttemptWasReset() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Reset race");
        int chapter = insertChapter(course, "Reset chapter");
        int question = addQuestion(chapter, "Explain the concept.", "SHORT_ANSWER");
        long id =
                practiceRepository
                        .save(
                                new AnswerAttempt(
                                        userId,
                                        question,
                                        UUID.randomUUID().toString(),
                                        "LESSON",
                                        "Saved answer",
                                        "RUNNING"))
                        .getId();
        AnswerAttempt inFlight = practiceRepository.findByUserIdAndId(userId, id).orElseThrow();
        jdbcTemplate.update("DELETE FROM practice_attempts WHERE id = ?", id);
        assertThrows(
                IllegalStateException.class,
                () ->
                        PracticeWorkerAccess.completeGrading(
                                practiceService,
                                inFlight,
                                new AnswerGrade(
                                        100, "Clear.", "Add examples.", "Expected explanation.")));
        assertEquals(
                "NOT_STARTED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM questions WHERE id = ?", String.class, question));
        assertEquals(
                "NOT_STARTED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM chapters WHERE id = ?", String.class, chapter));
        assertEquals(0, objectMapper.readTree(get("/progress").body()).path("totalXp").asInt());
        jdbcTemplate.update("DELETE FROM generated_courses WHERE id = ?", course);
        var removed =
                assertThrows(
                        org.springframework.web.server.ResponseStatusException.class,
                        () ->
                                PracticeWorkerAccess.completeGrading(
                                        practiceService,
                                        inFlight,
                                        new AnswerGrade(
                                                100,
                                                "Clear.",
                                                "Add examples.",
                                                "Expected explanation.")));
        assertEquals(404, removed.getStatusCode().value());
    }

    // Parallel answers must honor the pending-work limit and award XP once.
    @Test
    void concurrentCorrectAnswersAwardXpOnceAndBoundPendingWork() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Concurrent practice");
        int chapter = insertChapter(course, "Concurrent chapter");
        int question = addQuestion(chapter, "Choose an answer.", "MULTIPLE_CHOICE");
        String path = "/questions/" + question + "/attempts";
        String token = accessToken;
        Map<String, String> first =
                Map.of(
                        "mode",
                        "LESSON",
                        "answer",
                        "Expected",
                        "requestId",
                        UUID.randomUUID().toString());
        Map<String, String> second =
                Map.of(
                        "mode",
                        "LESSON",
                        "answer",
                        "Expected",
                        "requestId",
                        UUID.randomUUID().toString());
        CompletableFuture<HttpResponse<String>> pending =
                httpClient.sendAsync(
                        writeRequest("POST", path, first, token),
                        HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> other = post(path, second);
        HttpResponse<String> completed = pending.get(5, TimeUnit.SECONDS);
        assertEquals(200, completed.statusCode(), completed.body());
        assertEquals(200, other.statusCode(), other.body());
        assertEquals(
                10,
                objectMapper.readTree(completed.body()).path("xpAwarded").asInt()
                        + objectMapper.readTree(other.body()).path("xpAwarded").asInt());

        for (int count = 0; count < 10; count++) {
            jdbcTemplate.update(
                    """
                    INSERT INTO practice_attempts (user_id, question_id, request_id, mode, answer, status)
                    VALUES (?, ?, ?, 'LESSON', 'Saved answer', 'RUNNING')
                    """,
                    userId,
                    question,
                    UUID.randomUUID().toString());
        }
        assertEquals(
                409,
                post(
                                path,
                                Map.of(
                                        "mode",
                                        "LESSON",
                                        "answer",
                                        "Other",
                                        "requestId",
                                        UUID.randomUUID().toString()))
                        .statusCode());
        assertEquals(200, post(path, first).statusCode());
        jdbcTemplate.update(
                "UPDATE practice_attempts SET status = 'FAILED' WHERE user_id = ? AND status = 'RUNNING'",
                userId);
    }

    @Test
    void shortAnswersUseThePassingThresholdAndFailuresLeaveProgressAlone() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Short answers");
        int chapter = insertChapter(course, "Test questions");
        int question = addQuestion(chapter, "Explain the concept.", "SHORT_ANSWER");
        JsonNode failure =
                awaitAttempt(
                        answer(
                                question,
                                "LESSON",
                                "unavailable",
                                UUID.randomUUID().toString(),
                                202));
        assertEquals("FAILED", failure.path("status").asText());
        assertEquals(
                "NOT_STARTED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM questions WHERE id = ?", String.class, question));
        JsonNode resumed =
                objectMapper
                        .readTree(get("/chapters/" + chapter + "/questions").body())
                        .get(0)
                        .path("savedAttempt");
        assertEquals("unavailable", resumed.path("answer").asText());
        assertEquals("FAILED", resumed.path("status").asText());
        assertEquals("LESSON", resumed.path("mode").asText());

        JsonNode below =
                awaitAttempt(
                        answer(question, "LESSON", "partial", UUID.randomUUID().toString(), 202));
        assertEquals(69, below.path("score").asInt());
        assertEquals(0, below.path("xpAwarded").asInt());
        JsonNode passing =
                awaitAttempt(
                        answer(
                                question,
                                "LESSON",
                                "mostly correct",
                                UUID.randomUUID().toString(),
                                202));
        assertEquals(70, passing.path("score").asInt());
        assertEquals(10, passing.path("xpAwarded").asInt());
        HttpResponse<String> explained =
                post(
                        "/questions/" + question + "/explanations",
                        Map.of("attemptId", passing.path("id").asText()));
        assertEquals(200, explained.statusCode(), explained.body());
        assertEquals(
                "Sample grade.",
                objectMapper.readTree(explained.body()).path("explanation").asText());
    }

    @Test
    void shortAnswerReviewUpdatesStatusWithoutLessonXp() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Short-answer review");
        int chapter = insertChapter(course, "Review chapter");
        int question = addQuestion(chapter, "A review question?", "SHORT_ANSWER");
        jdbcTemplate.update("UPDATE questions SET status = 'INCORRECT' WHERE id = ?", question);
        JsonNode result =
                awaitAttempt(
                        answer(
                                question,
                                "REVIEW",
                                "mostly correct",
                                UUID.randomUUID().toString(),
                                202));
        assertEquals(70, result.path("score").asInt());
        assertEquals(0, result.path("xpAwarded").asInt());
        assertTrue(objectMapper.readTree(get("/chapters/" + chapter + "/review").body()).isEmpty());
    }

    private int addQuestion(int chapter, String title, String type) {
        jdbcTemplate.update(
                """
                INSERT INTO questions (chapter_id, question, question_type, correct_answer, explanation)
                VALUES (?, ?, ?, 'Expected', 'Review the example.')
                """,
                chapter,
                title,
                type);
        int id =
                jdbcTemplate.queryForObject(
                        "SELECT id FROM questions WHERE chapter_id = ? AND question = ?",
                        Integer.class,
                        chapter,
                        title);
        if ("MULTIPLE_CHOICE".equals(type)) {
            jdbcTemplate.update(
                    "INSERT INTO choices (question_id, choice_text) VALUES (?, 'Expected'), (?, 'Other')",
                    id,
                    id);
        }
        return id;
    }

    private JsonNode answer(
            int question, String mode, String text, String request, int expectedStatus)
            throws Exception {
        HttpResponse<String> response =
                post(
                        "/questions/" + question + "/attempts",
                        Map.of("mode", mode, "answer", text, "requestId", request));
        assertEquals(expectedStatus, response.statusCode(), response.body());
        return objectMapper.readTree(response.body());
    }

    private JsonNode awaitAttempt(JsonNode accepted) throws Exception {
        long id = accepted.path("id").asLong();
        for (int attempt = 0; attempt < 50; attempt++) {
            HttpResponse<String> response = get("/attempts/" + id);
            assertEquals(200, response.statusCode(), response.body());
            JsonNode result = objectMapper.readTree(response.body());
            String status = result.path("status").asText();
            if ("GRADED".equals(status) || "FAILED".equals(status)) {
                return result;
            }
            Thread.sleep(150);
        }
        throw new AssertionError("Answer grading did not finish.");
    }

    // Goal baselines and quest retries must preserve the totals shown to the candidate.
    @Test
    void goalsUseTheirStartingValueAndQuestClaimsAwardXpOnlyOnce() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Quest course");
        int chapter = insertChapter(course, "Test questions");
        jdbcTemplate.update(
                "INSERT INTO progress (user_id, course_id, xp) VALUES (?, ?, 40)", userId, course);
        HttpResponse<String> goal =
                post("/goals", Map.of("name", "Earn points", "type", "XP", "target", "100"));
        assertEquals(201, goal.statusCode(), goal.body());
        assertEquals(
                40, objectMapper.readTree(get("/goals").body()).get(0).path("startValue").asInt());
        for (int count = 1; count <= 20; count++) {
            jdbcTemplate.update(
                    """
                    INSERT INTO questions (chapter_id, question, status, updated_at)
                    VALUES (?, ?, 'COMPLETED', CURRENT_TIMESTAMP)
                    """,
                    chapter,
                    "Question " + count);
        }
        jdbcTemplate.update("UPDATE users SET daily_quest_last_reset = NULL WHERE id = ?", userId);
        assertTrue(
                objectMapper.readTree(get("/quests").body()).get(0).path("available").asBoolean());
        String daily = "/quests/daily/claims";
        Map<String, String> claim = Map.of("requestId", UUID.randomUUID().toString());
        Map<String, String> otherClaim = Map.of("requestId", UUID.randomUUID().toString());
        String token = accessToken;
        CompletableFuture<HttpResponse<String>> pendingClaim =
                httpClient.sendAsync(
                        writeRequest("POST", daily, claim, token),
                        HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> second =
                httpClient.send(
                        writeRequest("POST", daily, otherClaim, token),
                        HttpResponse.BodyHandlers.ofString());
        HttpResponse<String> first = pendingClaim.get(5, TimeUnit.SECONDS);
        HttpResponse<String> winner = first.statusCode() == 200 ? first : second;
        assertEquals(200, winner.statusCode(), winner.body());
        assertEquals(409, (first.statusCode() == 200 ? second : first).statusCode());
        assertEquals(900, objectMapper.readTree(winner.body()).path("xpAwarded").asInt());
        assertEquals(200, post(daily, first.statusCode() == 200 ? claim : otherClaim).statusCode());
        assertEquals(
                409, post(daily, Map.of("requestId", UUID.randomUUID().toString())).statusCode());
        assertEquals(
                900,
                objectMapper.readTree(get("/goals").body()).get(0).path("currentValue").asInt());
        int goalId = objectMapper.readTree(get("/goals").body()).get(0).path("id").asInt();
        String goalPath = "/goals/" + goalId;
        assertEquals(
                204,
                write(
                                "PATCH",
                                goalPath,
                                Map.of("name", "Earn more points", "type", "XP", "target", "1000"))
                        .statusCode());
        JsonNode updatedGoal = objectMapper.readTree(get("/goals").body()).get(0);
        assertEquals("Earn more points", updatedGoal.path("name").asText());
        assertEquals(1000, updatedGoal.path("target").asInt());
        assertEquals(40, updatedGoal.path("startValue").asInt());
        assertEquals(900, updatedGoal.path("currentValue").asInt());
        assertEquals(
                404,
                write(
                                "PATCH",
                                "/goals/-1",
                                Map.of("name", "Missing", "type", "XP", "target", "1000"))
                        .statusCode());
        assertEquals(
                204,
                write(
                                "PATCH",
                                goalPath,
                                Map.of(
                                        "name",
                                        "Answer more questions",
                                        "type",
                                        "QUESTIONS",
                                        "target",
                                        "30"))
                        .statusCode());
        JsonNode changedGoal = objectMapper.readTree(get("/goals").body()).get(0);
        assertEquals(20, changedGoal.path("startValue").asInt());
        assertEquals(0, changedGoal.path("currentValue").asInt());

        for (int count = 1; count <= 12; count++) {
            jdbcTemplate.update(
                    """
                    INSERT INTO chapters (course_id, chapter_number, status, completed_at)
                    VALUES (?, ?, 'COMPLETED', CURRENT_TIMESTAMP)
                    """,
                    course,
                    count + 1);
        }
        String monthly = "/quests/monthly/claims";
        HttpResponse<String> monthlyResult =
                post(monthly, Map.of("requestId", UUID.randomUUID().toString()));
        assertEquals(200, monthlyResult.statusCode(), monthlyResult.body());
        assertEquals(
                409, post(monthly, Map.of("requestId", UUID.randomUUID().toString())).statusCode());
        assertEquals(30940, objectMapper.readTree(get("/progress").body()).path("totalXp").asInt());
        assertEquals(7, objectMapper.readTree(get("/progress").body()).path("recentXp").size());
    }

    @Test
    void dashboardRestoresOnlyAnOwnedCourseAndChapter() throws Exception {
        HttpResponse<String> created = post("/auth/register", registration(""));
        assertEquals(201, created.statusCode(), created.body());
        int userId = objectMapper.readTree(created.body()).path("id").asInt();
        String otherUsername = username + "-other";
        jdbcTemplate.update("INSERT INTO users (username) VALUES (?)", otherUsername);
        int otherUser =
                jdbcTemplate.queryForObject(
                        "SELECT id FROM users WHERE username = ?", Integer.class, otherUsername);
        int technical = insertCourse(userId, "Technical");
        int softSkills = insertCourse(userId, "Soft skills");
        int otherCourse = insertCourse(otherUser, "Private course");
        int chapter = insertChapter(technical, "First chapter");
        int softSkillsChapter = insertChapter(softSkills, "Second chapter");
        jdbcTemplate.update(
                """
                INSERT INTO interview_prep (user_id, technical_course_id, softskills_course_id)
                VALUES (?, ?, ?)
                """,
                userId,
                technical,
                softSkills);
        jdbcTemplate.update(
                "INSERT INTO progress (user_id, course_id, xp) VALUES (?, ?, 42)",
                userId,
                technical);
        jdbcTemplate.update(
                "INSERT INTO questions (chapter_id, question, status) VALUES (?, 'Example?', 'INCORRECT')",
                chapter);

        assertEquals(200, login(username, PASSWORD).statusCode());
        assertEquals(2, objectMapper.readTree(get("/courses").body()).size());
        JsonNode first = objectMapper.readTree(get("/dashboard").body());
        assertEquals(technical, first.path("activeCourseId").asInt());
        assertEquals(chapter, first.path("activeChapterId").asInt());
        assertEquals(1, first.path("chapters").get(0).path("answeredCount").asInt());
        assertEquals(42, first.path("totalXp").asInt());
        assertEquals(404, get("/courses/" + otherCourse + "/chapters").statusCode());
        assertEquals(404, saveLocation(otherCourse, null).statusCode());
        assertEquals(404, saveLocation(technical, softSkillsChapter).statusCode());
        assertEquals(204, saveLocation(softSkills, softSkillsChapter).statusCode());
        accessToken = null;
        assertEquals(200, login(username, PASSWORD).statusCode());

        JsonNode restored = objectMapper.readTree(get("/dashboard").body());
        assertEquals(softSkills, restored.path("activeCourseId").asInt());
        assertEquals(softSkillsChapter, restored.path("activeChapterId").asInt());
        jdbcTemplate.update(
                "UPDATE generated_courses SET status = 'ARCHIVED' WHERE id = ?", softSkills);
        assertEquals(404, get("/courses/" + softSkills + "/chapters").statusCode());
        assertEquals(404, get("/courses/" + softSkills + "/review").statusCode());
        assertEquals(404, get("/chapters/" + softSkillsChapter + "/questions").statusCode());
        assertEquals(404, saveLocation(softSkills, softSkillsChapter).statusCode());
        JsonNode fallback = objectMapper.readTree(get("/dashboard").body());
        assertEquals(technical, fallback.path("activeCourseId").asInt());
        assertEquals(chapter, fallback.path("activeChapterId").asInt());
    }

    private int insertCourse(int userId, String title) {
        jdbcTemplate.update(
                "INSERT INTO generated_courses (user_id, course_title, status) VALUES (?, ?, 'ACTIVE')",
                userId,
                title);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM generated_courses WHERE user_id = ? AND course_title = ?",
                Integer.class,
                userId,
                title);
    }

    private int insertChapter(int courseId, String name) {
        jdbcTemplate.update(
                "INSERT INTO chapters (course_id, chapter_number, name) VALUES (?, 1, ?)",
                courseId,
                name);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM chapters WHERE course_id = ?", Integer.class, courseId);
    }

    private HttpResponse<String> saveLocation(int courseId, Integer chapterId) throws Exception {
        Map<String, Integer> body = new java.util.HashMap<>();
        body.put("courseId", courseId);
        body.put("chapterId", chapterId);
        HttpRequest request =
                request("/me/navigation", accessToken)
                        .header("Content-Type", "application/json")
                        .PUT(
                                HttpRequest.BodyPublishers.ofString(
                                        objectMapper.writeValueAsString(body)))
                        .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private Map<String, String> registration(String email) {
        return Map.of("username", username, "email", email, "password", PASSWORD);
    }

    private String hashFor(String name) {
        return jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE username = ?", String.class, name);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return httpClient.send(
                request(path, accessToken).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, Map<String, String> body) throws Exception {
        return write("POST", path, body);
    }

    private HttpResponse<String> write(String method, String path, Map<String, String> body)
            throws Exception {
        String token = "/auth/register".equals(path) ? null : accessToken;
        return httpClient.send(
                writeRequest(method, path, body, token), HttpResponse.BodyHandlers.ofString());
    }

    private HttpRequest writeRequest(
            String method, String path, Map<String, String> body, String token) throws Exception {
        return request(path, token)
                .header("Content-Type", "application/json")
                .method(
                        method,
                        HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
    }

    private HttpRequest.Builder request(String path, String token) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return builder;
    }

    @Test
    void profileChangesInvalidateOtherTokensAndDeletionRemovesOwnedData() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Owned course");
        int chapter = insertChapter(course, "Owned chapter");
        int question = addQuestion(chapter, "Owned question?", "MULTIPLE_CHOICE");
        practiceRepository.save(
                new AnswerAttempt(
                        userId,
                        question,
                        UUID.randomUUID().toString(),
                        "LESSON",
                        "Other",
                        "FAILED"));
        jdbcTemplate.update(
                "INSERT INTO user_goals (user_id, goal_name, goal_type, target_value, start_value)"
                        + " VALUES (?, 'Owned goal', 'XP', 100, 0)",
                userId);
        jdbcTemplate.update(
                "INSERT INTO onboarding_cv (user_id, extracted_text) VALUES (?, 'Synthetic resume')",
                userId);
        jdbcTemplate.update(
                """
                INSERT INTO course_generation_jobs
                    (user_id, request_id, status, interview_type, language, timeline, context)
                VALUES (?, ?, 'FAILED', 'JOB', 'ENGLISH', 'LATER', 'Synthetic interview')
                """,
                userId,
                UUID.randomUUID().toString());
        jdbcTemplate.update(
                "INSERT INTO quest_claims (user_id, request_id, quest_type, xp_awarded) VALUES (?, ?, 'daily', 900)",
                userId,
                UUID.randomUUID().toString());
        jdbcTemplate.update(
                "INSERT INTO progress (user_id, course_id, xp) VALUES (?, ?, 10)", userId, course);
        String reservedName = username + "-reserved";
        assertEquals(
                201,
                post("/auth/register", Map.of("username", reservedName, "password", PASSWORD))
                        .statusCode());
        assertEquals(409, write("PATCH", "/me", Map.of("username", reservedName)).statusCode());
        assertEquals(400, write("PATCH", "/me", Map.of("username", "invalid@name")).statusCode());

        String name = username + "-renamed";
        HttpResponse<String> updated = write("PATCH", "/me", Map.of("username", name));
        assertEquals(200, updated.statusCode(), updated.body());
        assertEquals(name, objectMapper.readTree(get("/me").body()).path("username").asText());
        String firstToken = accessToken;
        assertEquals(200, login(name, PASSWORD).statusCode());
        String secondToken = accessToken;
        accessToken = firstToken;
        String replacement = "synthetic-updated-password";
        assertEquals(
                400,
                write(
                                "PUT",
                                "/me/password",
                                Map.of("currentPassword", "wrong", "newPassword", replacement))
                        .statusCode());
        assertEquals(
                204,
                write(
                                "PUT",
                                "/me/password",
                                Map.of("currentPassword", PASSWORD, "newPassword", replacement))
                        .statusCode());
        assertEquals(401, get("/me").statusCode());
        accessToken = secondToken;
        assertEquals(401, get("/me").statusCode());
        assertEquals(401, login(name, PASSWORD).statusCode());
        assertEquals(200, login(name, replacement).statusCode());
        assertEquals(
                204, post("/me/account-deletion", Map.of("password", replacement)).statusCode());
        assertEquals(401, get("/me").statusCode());
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM generated_courses WHERE id = ?",
                        Integer.class,
                        course));
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM progress WHERE user_id = ?", Integer.class, userId));
        for (String table :
                List.of(
                        "practice_attempts",
                        "quest_claims",
                        "user_goals",
                        "onboarding_cv",
                        "course_generation_jobs",
                        "user_roles")) {
            assertEquals(
                    0,
                    jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM " + table + " WHERE user_id = ?",
                            Integer.class,
                            userId),
                    table);
        }
    }

    @Test
    void administratorCanFilterUsersResetProgressAndManageCourses() throws Exception {
        int adminId = registerAndSignIn();
        jdbcTemplate.update(
                "INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = 'SUPER_ADMIN'",
                adminId);
        assertEquals(200, login(username, PASSWORD).statusCode());
        String candidateName = username + "-managed";
        jdbcTemplate.update("INSERT INTO users (username) VALUES (?)", candidateName);
        int candidateId =
                jdbcTemplate.queryForObject(
                        "SELECT id FROM users WHERE username = ?", Integer.class, candidateName);
        int courseId = insertCourse(candidateId, "Managed course");
        int chapterId = insertChapter(courseId, "Managed chapter");
        jdbcTemplate.update("UPDATE chapters SET status = 'COMPLETED' WHERE id = ?", chapterId);
        jdbcTemplate.update(
                "UPDATE generated_courses SET status = 'COMPLETED' WHERE id = ?", courseId);
        jdbcTemplate.update(
                "INSERT INTO progress (user_id, course_id, xp) VALUES (?, ?, 50)",
                candidateId,
                courseId);

        HttpResponse<String> filtered =
                get("/admin/users?search=" + candidateName + "&status=ACTIVE");
        assertEquals(200, filtered.statusCode(), filtered.body());
        assertEquals(1, objectMapper.readTree(filtered.body()).path("total").asInt());
        String user = "/admin/users/" + candidateId;
        assertEquals(204, post(user + "/xp-reset", Map.of()).statusCode());
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT SUM(xp) FROM progress WHERE user_id = ?",
                        Integer.class,
                        candidateId));
        assertEquals(
                "COMPLETED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM chapters WHERE id = ?", String.class, chapterId));
        assertEquals(204, post(user + "/progress-reset", Map.of()).statusCode());
        assertEquals(
                "NOT_STARTED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM chapters WHERE id = ?", String.class, chapterId));
        assertEquals(
                "ACTIVE",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM generated_courses WHERE id = ?",
                        String.class,
                        courseId));
        assertEquals(204, write("PATCH", user, Map.of("active", "false")).statusCode());
        assertEquals(
                1,
                objectMapper
                        .readTree(
                                get("/admin/users?search=" + candidateName + "&status=SUSPENDED")
                                        .body())
                        .path("total")
                        .asInt());
        assertEquals(204, write("PATCH", user, Map.of("active", "true")).statusCode());
        HttpResponse<String> overviewResponse = get("/admin/overview");
        assertEquals(200, overviewResponse.statusCode());
        JsonNode overview = objectMapper.readTree(overviewResponse.body());
        assertEquals(
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM questions WHERE status IN (\'COMPLETED\', \'INCORRECT\')",
                        Integer.class),
                overview.path("answeredQuestions").asInt());
        assertTrue(overview.path("averageXp").asDouble() >= 0);
        for (int number = 0; number < 21; number++) {
            jdbcTemplate.update(
                    "INSERT INTO users (username) VALUES (?)", candidateName + "-page-" + number);
            insertCourse(candidateId, "Page course " + candidateName + " " + number);
        }
        JsonNode userPage =
                objectMapper.readTree(
                        get("/admin/users?search=" + candidateName + "&page=1").body());
        assertEquals(22, userPage.path("total").asInt());
        assertEquals(2, userPage.path("items").size());
        JsonNode coursePage =
                objectMapper.readTree(
                        get("/admin/courses?search=Page%20course%20" + candidateName + "&page=1")
                                .body());
        assertEquals(21, coursePage.path("total").asInt());
        assertEquals(1, coursePage.path("items").size());

        String course = "/admin/courses/" + courseId;
        assertEquals(204, write("PATCH", course, Map.of("status", "ARCHIVED")).statusCode());
        assertEquals("ARCHIVED", objectMapper.readTree(get(course).body()).path("status").asText());
        assertEquals(204, write("PATCH", course, Map.of("status", "ACTIVE")).statusCode());
        assertEquals(204, write("DELETE", course, Map.of()).statusCode());
        assertEquals(404, get(course).statusCode());
    }

    @Test
    void adminSearchRetainsBackslashEscaping() throws Exception {
        int adminId = registerAndSignIn();
        jdbcTemplate.update(
                "INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = 'SUPER_ADMIN'",
                adminId);
        assertEquals(200, login(username, PASSWORD).statusCode());
        String prefix = username + "-escaped";
        jdbcTemplate.update(
                "INSERT INTO users (username) VALUES (?), (?)", prefix + "_name", prefix + "Xname");
        int matchingCourse = insertCourse(adminId, prefix + "_course");
        insertCourse(adminId, prefix + "Xcourse");

        HttpResponse<String> usersResponse = get("/admin/users?search=" + prefix + "%5C_");
        assertEquals(200, usersResponse.statusCode(), usersResponse.body());
        JsonNode users = objectMapper.readTree(usersResponse.body());
        assertEquals(1, users.path("total").asInt());
        assertEquals(prefix + "_name", users.path("items").get(0).path("username").asText());

        HttpResponse<String> coursesResponse =
                get("/admin/courses?search=" + prefix + "%5C_course");
        assertEquals(200, coursesResponse.statusCode(), coursesResponse.body());
        JsonNode courses = objectMapper.readTree(coursesResponse.body());
        assertEquals(1, courses.path("total").asInt());
        assertEquals(matchingCourse, courses.path("items").get(0).path("id").asInt());
    }

    @Test
    void bearerAuthenticationRejectsBadHeadersTamperingAndCookiesAndCreatesNoSession()
            throws Exception {
        registerAndSignIn();
        var request = MockMvcRequestBuilders.get("/api/v1/me");
        var authenticated =
                mockMvc.perform(request.header("Authorization", "Bearer " + accessToken))
                        .andReturn();
        assertEquals(200, authenticated.getResponse().getStatus());
        assertNull(authenticated.getRequest().getSession(false));

        var anonymous = mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/me")).andReturn();
        assertEquals(401, anonymous.getResponse().getStatus());
        assertNull(anonymous.getRequest().getSession(false));

        int signature = accessToken.lastIndexOf('.') + 1;
        String tampered =
                accessToken.substring(0, signature)
                        + (accessToken.charAt(signature) == 'A' ? 'B' : 'A')
                        + accessToken.substring(signature + 1);
        for (String header :
                List.of("Basic abc", "Bearer", "Bearer malformed", "Bearer " + tampered)) {
            var result =
                    httpClient.send(
                            HttpRequest.newBuilder(uri("/me"))
                                    .header("Authorization", header)
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            assertEquals(401, result.statusCode());
            assertEquals("Bearer", result.headers().firstValue("WWW-Authenticate").orElseThrow());
            assertTrue(result.headers().allValues("Set-Cookie").isEmpty());
        }
        var cookieOnly =
                httpClient.send(
                        HttpRequest.newBuilder(uri("/me"))
                                .header("Cookie", "JSESSIONID=" + accessToken)
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.ofString());
        assertEquals(401, cookieOnly.statusCode());
        assertEquals(404, get("/auth/csrf").statusCode());
    }

    // Calling a proxied service directly must enforce the same identity rule.
    @Test
    void methodSecurityChecksSpringBeansAndRejectsAnotherUsersIdentity() throws Exception {
        int myId = registerAndSignIn();
        assertThrows(
                AuthenticationCredentialsNotFoundException.class,
                () -> adminService.users("%", "", "", 0));
        assertThrows(
                AuthenticationCredentialsNotFoundException.class,
                () -> accountService.getActiveAccount(myId));
        SecurityContextHolder.getContext()
                .setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(
                                username, null, List.of()));
        assertThrows(AccessDeniedException.class, () -> accountService.getActiveAccount(myId));
        var accountPrincipal = accountDetailsService.loadUserByUsername(username);
        authenticate(accountPrincipal);
        assertThrows(AccessDeniedException.class, () -> adminService.users("%", "", "", 0));
        assertThrows(AccessDeniedException.class, adminService::overview);
        assertThrows(AccessDeniedException.class, () -> adminService.changeCourse(-1, "ARCHIVED"));
        assertThrows(AccessDeniedException.class, () -> dashboardService.load(myId + 1));
        assertThrows(
                AccessDeniedException.class, () -> dashboardService.saveLocation(myId + 1, null));
        assertThrows(AccessDeniedException.class, () -> accountService.getActiveAccount(myId + 1));
        assertEquals(myId, accountService.getActiveAccount(myId).getId());
        assertTrue(dashboardService.load(myId).getCourses().isEmpty());

        addRole(myId, "SUPER_ADMIN");
        authenticate(accountDetailsService.loadUserByUsername(username));
        assertTrue(adminService.roles().contains("SUPER_ADMIN"));
        assertTrue(adminService.users("%", "", "", 0).total() >= 1);
        assertTrue(adminService.overview().users() >= 1);
    }

    // Changes to database authorities must be seen by a token that is still valid.
    @Test
    void eachAdministrativePermissionAppliesOnlyToItsOwnRoutesAndUpdatesOnExistingToken()
            throws Exception {
        int viewer = registerAndSignIn();
        String targetName = "target-" + UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO users (username) VALUES (?)", targetName);
        int target =
                jdbcTemplate.queryForObject(
                        "SELECT id FROM users WHERE username = ?", Integer.class, targetName);
        int course = insertCourse(target, "Restricted course");
        String userPath = "/admin/users/" + target;
        String coursePath = "/admin/courses/" + course;

        assertEquals(403, get(userPath).statusCode());
        assertEquals(403, write("PATCH", userPath, Map.of("active", "false")).statusCode());
        assertEquals(403, post(userPath + "/xp-reset", Map.of()).statusCode());
        assertEquals(403, post(userPath + "/progress-reset", Map.of()).statusCode());
        assertEquals(403, get(coursePath).statusCode());
        assertEquals(403, write("PATCH", coursePath, Map.of("status", "ARCHIVED")).statusCode());
        assertEquals(403, write("DELETE", coursePath, Map.of()).statusCode());
        assertEquals(403, get("/admin/analytics").statusCode());

        int delegatedRole = addDelegatedRole(viewer);
        grantPermission(delegatedRole, "manage_users");
        assertEquals(200, get("/admin/users").statusCode());
        assertEquals(200, get(userPath).statusCode());
        assertEquals(200, get("/admin/users/roles").statusCode());
        assertEquals(204, post(userPath + "/xp-reset", Map.of()).statusCode());
        assertEquals(204, post(userPath + "/progress-reset", Map.of()).statusCode());
        assertEquals(403, write("PATCH", userPath, Map.of("role", "SUPER_ADMIN")).statusCode());
        assertEquals(204, write("PATCH", userPath, Map.of("role", "CANDIDATE")).statusCode());
        assertEquals(403, write("PATCH", userPath, Map.of("role", "candidate")).statusCode());
        assertEquals(
                403,
                write("PATCH", "/admin/users/" + viewer, Map.of("active", "false")).statusCode());
        assertEquals(403, get("/admin/courses").statusCode());
        assertEquals(403, get("/admin/overview").statusCode());
        addRole(target, "SUPER_ADMIN");
        assertEquals(403, write("PATCH", userPath, Map.of("active", "false")).statusCode());
        assertEquals(403, post(userPath + "/xp-reset", Map.of()).statusCode());
        assertEquals(403, post(userPath + "/progress-reset", Map.of()).statusCode());

        jdbcTemplate.update("DELETE FROM role_permissions WHERE role_id = ?", delegatedRole);
        grantPermission(delegatedRole, "manage_courses");
        assertEquals(403, get("/admin/users").statusCode());
        assertEquals(403, get("/admin/analytics").statusCode());
        assertEquals(200, get("/admin/courses").statusCode());
        assertEquals(200, get(coursePath).statusCode());
        assertEquals(204, write("PATCH", coursePath, Map.of("status", "ARCHIVED")).statusCode());
        assertEquals(204, write("PATCH", coursePath, Map.of("status", "ACTIVE")).statusCode());
        assertEquals(204, write("DELETE", coursePath, Map.of()).statusCode());

        jdbcTemplate.update("DELETE FROM role_permissions WHERE role_id = ?", delegatedRole);
        grantPermission(delegatedRole, "view_analytics");
        assertEquals(403, get("/admin/users/roles").statusCode());
        assertEquals(403, get("/admin/courses").statusCode());
        assertEquals(200, get("/admin/overview").statusCode());
        assertEquals(200, get("/admin/analytics").statusCode());

        jdbcTemplate.update(
                "DELETE FROM user_roles WHERE user_id = ? AND role_id = ?", viewer, delegatedRole);
        assertEquals(403, get("/admin/analytics").statusCode());
        assertEquals(200, get("/dashboard").statusCode());
    }

    @Test
    void suspensionReactivationAndAdministratorRoleEditsLeaveOldTokensRevoked() throws Exception {
        int candidate = registerAndSignIn();
        String originalToken = accessToken;
        String candidateName = username;
        username = "admin-" + UUID.randomUUID();
        int adminId = registerAndSignIn();
        addRole(adminId, "SUPER_ADMIN");
        String administratorToken = accessToken;
        String userPath = "/admin/users/" + candidate;
        String ownPath = "/admin/users/" + adminId;

        assertEquals(400, write("PATCH", ownPath, Map.of("active", "false")).statusCode());
        assertEquals(400, write("PATCH", ownPath, Map.of("role", "CANDIDATE")).statusCode());
        assertEquals(403, write("PATCH", userPath, Map.of("role", "super_admin")).statusCode());
        assertEquals(204, write("PATCH", userPath, Map.of("active", "false")).statusCode());
        accessToken = originalToken;
        assertEquals(401, get("/me").statusCode());
        accessToken = administratorToken;
        assertEquals(204, write("PATCH", userPath, Map.of("active", "true")).statusCode());
        accessToken = originalToken;
        assertEquals(401, get("/me").statusCode());
        assertEquals(200, login(candidateName, PASSWORD).statusCode());
        String reactivatedToken = accessToken;
        accessToken = administratorToken;
        assertEquals(204, write("PATCH", userPath, Map.of("role", "SUPER_ADMIN")).statusCode());
        accessToken = reactivatedToken;
        assertEquals(401, get("/me").statusCode());
        assertEquals(200, login(candidateName, PASSWORD).statusCode());
        assertEquals(200, get("/admin/users").statusCode());
    }

    // Grading in flight must respect a later account suspension.
    @Test
    void workerCannotGrantProgressToASuspendedAccount() throws Exception {
        int userId = registerAndSignIn();
        int course = insertCourse(userId, "Suspension during grading");
        int chapter = insertChapter(course, "Chapter");
        int question = addQuestion(chapter, "Question?", "SHORT_ANSWER");
        long id =
                practiceRepository
                        .save(
                                new AnswerAttempt(
                                        userId,
                                        question,
                                        UUID.randomUUID().toString(),
                                        "LESSON",
                                        "Saved answer",
                                        "RUNNING"))
                        .getId();
        AnswerAttempt inFlight = practiceRepository.findByUserIdAndId(userId, id).orElseThrow();
        jdbcTemplate.update("UPDATE users SET is_active = FALSE WHERE id = ?", userId);
        assertThrows(
                BadCredentialsException.class,
                () ->
                        PracticeWorkerAccess.completeGrading(
                                practiceService,
                                inFlight,
                                new AnswerGrade(100, "Clear.", "More detail.", "Feedback.")));
        assertEquals(
                "NOT_STARTED",
                jdbcTemplate.queryForObject(
                        "SELECT status FROM questions WHERE id = ?", String.class, question));
        assertEquals(
                0,
                jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM progress WHERE user_id = ?", Integer.class, userId));
        assertEquals(
                "RUNNING",
                practiceRepository.findByUserIdAndId(userId, id).orElseThrow().getStatus());
    }

    private void authenticate(AccountPrincipal accountPrincipal) {
        SecurityContextHolder.getContext()
                .setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(
                                accountPrincipal, null, accountPrincipal.getAuthorities()));
    }

    private void addRole(int user, String role) {
        jdbcTemplate.update(
                "INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE name = ?",
                user,
                role);
    }

    private int addDelegatedRole(int user) {
        String name = "delegated-" + UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO roles (name) VALUES (?)", name);
        addRole(user, name);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM roles WHERE name = ?", Integer.class, name);
    }

    private void grantPermission(int role, String permission) {
        jdbcTemplate.update(
                "INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name = ?",
                role,
                permission);
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + "/api/v1" + path);
    }
}
