package com.interviewai.backend.integration;

import com.interviewai.backend.integration.ai.CourseGenerator;
import com.interviewai.backend.integration.ai.OpenRouterGradingClient;
import com.interviewai.backend.integration.document.CvTextExtractor;
import com.interviewai.backend.integration.ai.AnswerGrade;
import com.interviewai.backend.integration.ai.CourseInput;
import com.interviewai.backend.integration.ai.GeneratedCourse;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Checks configured providers with synthetic interview and CV data.
@EnabledIfSystemProperty(named = "interviewai.provider.acceptance", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DirtiesContext
class ProviderAcceptanceTest {

    @Autowired private CourseGenerator courseGenerator;
    @Autowired private OpenRouterGradingClient openRouterGradingClient;
    @Autowired private CvTextExtractor cvTextExtractor;

    @Value("${interviewai.gemini.url}")
    private URI geminiUrl;

    @Value("${interviewai.openrouter.model}")
    private String gradingModel;

    // Exercise both tracks using a CV extracted by the backend.
    @Test
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    void geminiGeneratesBothCoursesFromSyntheticCvText() throws Exception {
        String resume = "Synthetic candidate: Java programmer with experience in REST and SQL.";
        String cvText = cvTextExtractor.extract(syntheticPdf(resume));
        assertEquals(resume, cvText);
        CourseInput courseInput =
                new CourseInput(
                        "JOB",
                        "ENGLISH",
                        "LATER",
                        "Junior Java developer",
                        "Practice explaining work on a small Spring Boot application.",
                        cvText);
        Instant start = Instant.now();
        String path = geminiUrl.getPath();
        System.out.println("Gemini endpoint path: " + path);
        GeneratedCourse technical = courseGenerator.generate(courseInput, true, step -> {});
        GeneratedCourse softSkills = courseGenerator.generate(courseInput, false, step -> {});
        assertCompleteCourse(technical);
        assertCompleteCourse(softSkills);
        System.out.println(
                "Gemini accepted both courses after "
                        + Duration.between(start, Instant.now()).toSeconds()
                        + " seconds.");
    }

    // Check that live grading and explanation responses can be parsed.
    @Test
    @Timeout(value = 2, unit = TimeUnit.MINUTES)
    void openRouterGradesAndExplainsSyntheticAnswers() throws Exception {
        String question = "What does HTTP 404 mean?";
        String expectedAnswer = "The server could not find the requested resource.";
        String answer = "The requested resource was not found.";
        System.out.println("OpenRouter model: " + gradingModel);
        Instant start = Instant.now();
        AnswerGrade answerGrade = openRouterGradingClient.grade(question, expectedAnswer, answer);
        assertTrue(answerGrade.score() >= 0 && answerGrade.score() <= 100);
        assertFalse(answerGrade.explanation().isBlank());
        assertFalse(openRouterGradingClient.explain(question, expectedAnswer, answer).isBlank());
        System.out.println(
                "OpenRouter returned a score and explanation after "
                        + Duration.between(start, Instant.now()).toSeconds()
                        + " seconds.");
    }

    // Validate the expected course shape before calling a provider response acceptable.
    private void assertCompleteCourse(GeneratedCourse course) {
        assertFalse(course.getTitle().isBlank());
        assertEquals(12, course.getChapters().size());
        course.getChapters().forEach(chapter -> assertEquals(40, chapter.getQuestions().size()));
    }

    // Build a small CV in memory so the test uses no candidate documents.
    private MockMultipartFile syntheticPdf(String text) throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(50, 720);
                content.showText(text);
                content.endText();
            }
            document.save(data);
        }
        return new MockMultipartFile(
                "cv", "synthetic-cv.pdf", "application/pdf", data.toByteArray());
    }
}
