package com.interviewai.backend.service;

import com.interviewai.backend.dto.response.CourseJob;
import com.interviewai.backend.model.entity.GenerationJob;
import com.interviewai.backend.repository.CourseJobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

// Coordinates candidate requests and status reads for background generation.
@Service
public class CourseJobService {

    private final CourseJobRepository courseJobRepository;
    private final AccountService accountService;

    public CourseJobService(
            CourseJobRepository courseJobRepository, AccountService accountService) {
        this.courseJobRepository = courseJobRepository;
        this.accountService = accountService;
    }

    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public CourseJob start(int userId, String requestId, Long retryJobId) {
        accountService.lockActiveAccount(userId);

        // A repeated request gets its original job, even after the job finishes.
        Optional<GenerationJob> existing =
                courseJobRepository.findByUserIdAndRequestId(userId, requestId);
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }

        if (retryJobId != null) {
            String status = requireJob(userId, retryJobId).getStatus();
            if (!"FAILED".equals(status) && !"INTERRUPTED".equals(status)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Only a stopped generation can be retried.");
            }
        }
        // One candidate can have only one active job at a time.
        if (courseJobRepository.existsByUserIdAndStatusIn(userId, List.of("QUEUED", "RUNNING"))) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "A course is already being generated. Open Generation status from the dashboard.");
        }
        if (courseJobRepository.queue(userId, requestId) != 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Save interview preferences first.");
        }
        return toResponse(
                courseJobRepository.findByUserIdAndRequestId(userId, requestId).orElseThrow());
    }

    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public CourseJob get(int userId, long jobId) {
        return toResponse(requireJob(userId, jobId));
    }

    // Returns the job that the desktop can show after sign-in.
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public Optional<CourseJob> latest(int userId) {
        return courseJobRepository
                .findFirstByUserIdOrderByIdDesc(userId)
                .map(CourseJobService::toResponse);
    }

    // An owner-scoped lookup makes another user's job unavailable.
    private GenerationJob requireJob(int userId, long jobId) {
        return courseJobRepository
                .findByUserIdAndId(userId, jobId)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Generation job unavailable."));
    }

    private static CourseJob toResponse(GenerationJob job) {
        return new CourseJob(
                job.getId(),
                job.getUserId(),
                job.getStatus(),
                job.getProgress(),
                job.getMessage(),
                job.getTechnicalCourseId(),
                job.getSoftSkillsCourseId());
    }
}
