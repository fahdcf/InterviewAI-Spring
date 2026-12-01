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

@RestController
@RequestMapping("/api/v1")
public class PracticeController {

    private final PracticeService practice;

    public PracticeController(PracticeService practice) {
        this.practice = practice;
    }

    @GetMapping("/chapters/{id}/questions")
    public List<PracticeQuestionResponse> lesson(@AuthenticationPrincipal AccountPrincipal account, @PathVariable int id) {
        return practice.questions(account.getUserId(), id, false);
    }

    @GetMapping("/chapters/{id}/review")
    public List<PracticeQuestionResponse> chapterReview(@AuthenticationPrincipal AccountPrincipal account,
            @PathVariable int id) {
        return practice.questions(account.getUserId(), id, true);
    }

    @GetMapping("/courses/{id}/review")
    public List<PracticeQuestionResponse> courseReview(@AuthenticationPrincipal AccountPrincipal account,
            @PathVariable int id) {
        return practice.courseReview(account.getUserId(), id);
    }

    @PostMapping("/questions/{id}/attempts")
    public ResponseEntity<AttemptResponse> submit(@AuthenticationPrincipal AccountPrincipal account,
            @PathVariable int id, @Valid @RequestBody AttemptRequest request) {
        AttemptResponse result = practice.submit(account.getUserId(), id, request);
        if ("QUEUED".equals(result.status()) || "RUNNING".equals(result.status())) {
            return ResponseEntity.accepted().body(result);
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping("/questions/{id}/explanations")
    public Map<String, String> explanation(@AuthenticationPrincipal AccountPrincipal account,
            @PathVariable int id, @Valid @RequestBody ExplanationRequest request) {
        return Map.of("explanation", practice.explain(account.getUserId(), id, request.attemptId()));
    }

    public record ExplanationRequest(@Positive long attemptId) {
    }

    @GetMapping("/attempts/{id}")
    public AttemptResponse attempt(@AuthenticationPrincipal AccountPrincipal account, @PathVariable long id) {
        return practice.attempt(account.getUserId(), id);
    }
}
