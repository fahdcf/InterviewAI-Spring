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

@Service
@PreAuthorize("isAuthenticated() and principal.userId == #userId")
public class CourseJobService {

    private final CourseJobRepository jobs;
    private final AccountService accounts;

    public CourseJobService(CourseJobRepository jobs, AccountService accounts) {
        this.jobs = jobs;
        this.accounts = accounts;
    }

    @Transactional
    public CourseJob start(int userId, String requestId, Long retryJobId) {
        accounts.lockActiveAccount(userId);
        Optional<GenerationJob> existing = jobs.findByUserIdAndRequestId(userId, requestId);
        if (existing.isPresent()) {
            return toResponse(existing.get());
        }
        if (retryJobId != null) {
            String status = requireJob(userId, retryJobId).getStatus();
            if (!"FAILED".equals(status) && !"INTERRUPTED".equals(status)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a stopped generation can be retried.");
            }
        }
        if (jobs.existsByUserIdAndStatusIn(userId, List.of("QUEUED", "RUNNING"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "A course is already being generated. Open Generation status from the dashboard.");
        }
        if (jobs.queue(userId, requestId) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Save interview preferences first.");
        }
        return toResponse(jobs.findByUserIdAndRequestId(userId, requestId).orElseThrow());
    }

    public CourseJob get(int userId, long jobId) {
        return toResponse(requireJob(userId, jobId));
    }

    public Optional<CourseJob> latest(int userId) {
        return jobs.findFirstByUserIdOrderByIdDesc(userId).map(CourseJobService::toResponse);
    }

    private GenerationJob requireJob(int userId, long jobId) {
        return jobs.findByUserIdAndId(userId, jobId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Generation job unavailable."));
    }

    private static CourseJob toResponse(GenerationJob job) {
        return new CourseJob(job.getId(), job.getUserId(), job.getStatus(), job.getProgress(), job.getMessage(),
                job.getTechnicalCourseId(), job.getSoftSkillsCourseId());
    }
}
