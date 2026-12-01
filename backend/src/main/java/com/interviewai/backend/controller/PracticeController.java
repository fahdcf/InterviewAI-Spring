package com.interviewai.backend.controller;

import com.interviewai.backend.dto.request.AttemptRequest;
import com.interviewai.backend.dto.response.AttemptResponse;
import com.interviewai.backend.dto.response.PracticeQuestionResponse;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.PracticeService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

// Routes practice, review, grading status, and answer explanations.
@RestController
@RequestMapping("/api/v1")
public class PracticeController {

    private final PracticeService practiceService;

    public PracticeController(PracticeService practiceService) {
        this.practiceService = practiceService;
    }

    // Loads the available questions from the requested chapter.
    @GetMapping("/chapters/{id}/questions")
    public List<PracticeQuestionResponse> lesson(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable int id) {
        return practiceService.questions(accountPrincipal.getUserId(), id, false);
    }

    @GetMapping("/chapters/{id}/review")
    public List<PracticeQuestionResponse> chapterReview(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable int id) {
        return practiceService.questions(accountPrincipal.getUserId(), id, true);
    }

    // Allows the candidate to review incorrect questions across a course.
    @GetMapping("/courses/{id}/review")
    public List<PracticeQuestionResponse> courseReview(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable int id) {
        return practiceService.courseReview(accountPrincipal.getUserId(), id);
    }

    // The HTTP response distinguishes completed grading from a pending attempt.
    @PostMapping("/questions/{id}/attempts")
    public ResponseEntity<AttemptResponse> submit(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @PathVariable int id,
            @Valid @RequestBody AttemptRequest attemptRequest) {
        AttemptResponse attemptResponse =
                practiceService.submit(accountPrincipal.getUserId(), id, attemptRequest);
        if ("QUEUED".equals(attemptResponse.status())
                || "RUNNING".equals(attemptResponse.status())) {
            return ResponseEntity.accepted().body(attemptResponse);
        }
        return ResponseEntity.ok(attemptResponse);
    }

    // The attempt must belong to the caller and match the question.
    @PostMapping("/questions/{id}/explanations")
    public Map<String, String> explanation(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @PathVariable int id,
            @Valid @RequestBody ExplanationRequest explanationRequest) {
        return Map.of(
                "explanation",
                practiceService.explain(
                        accountPrincipal.getUserId(), id, explanationRequest.attemptId()));
    }

    public record ExplanationRequest(@Positive long attemptId) {}

    // The desktop polls this route for a background grade.
    @GetMapping("/attempts/{id}")
    public AttemptResponse attempt(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable long id) {
        return practiceService.attempt(accountPrincipal.getUserId(), id);
    }
}
