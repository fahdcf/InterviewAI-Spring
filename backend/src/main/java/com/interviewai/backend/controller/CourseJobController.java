package com.interviewai.backend.controller;

import com.interviewai.backend.dto.response.CourseJob;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.CourseJobService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Exposes course generation as a background job the desktop can poll.
@RestController
@RequestMapping("/api/v1/course-jobs")
public class CourseJobController {

    private final CourseJobService courseJobService;

    public CourseJobController(CourseJobService courseJobService) {
        this.courseJobService = courseJobService;
    }

    // An accepted response returns the job before generation is complete.
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CourseJob start(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @Valid @RequestBody JobRequest jobRequest) {
        return courseJobService.start(
                accountPrincipal.getUserId(), jobRequest.getRequestId().toString(), null);
    }

    // Retries pass the stopped job ID alongside a fresh request ID from the client.
    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CourseJob retry(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @PathVariable long id,
            @Valid @RequestBody JobRequest jobRequest) {
        return courseJobService.start(
                accountPrincipal.getUserId(), jobRequest.getRequestId().toString(), id);
    }

    // An empty response means the signed-in account has no job to show.
    @GetMapping("/latest")
    public ResponseEntity<CourseJob> latest(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return courseJobService
                .latest(accountPrincipal.getUserId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    // Polling returns the state of one job owned by the current account.
    @GetMapping("/{id}")
    public CourseJob get(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable long id) {
        return courseJobService.get(accountPrincipal.getUserId(), id);
    }

    public static class JobRequest {
        @NotNull private UUID requestId;

        public UUID getRequestId() {
            return requestId;
        }

        public void setRequestId(UUID requestId) {
            this.requestId = requestId;
        }
    }
}
