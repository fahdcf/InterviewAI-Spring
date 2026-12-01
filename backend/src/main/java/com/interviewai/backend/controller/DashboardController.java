package com.interviewai.backend.controller;

import com.interviewai.backend.dto.request.NavigationRequest;
import com.interviewai.backend.dto.response.ChapterSummary;
import com.interviewai.backend.dto.response.CourseSummary;
import com.interviewai.backend.dto.response.DashboardResponse;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.DashboardService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/dashboard")
    public DashboardResponse dashboard(@AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return dashboardService.load(accountPrincipal.getUserId());
    }

    @GetMapping("/courses")
    public List<CourseSummary> courses(@AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return dashboardService.listCourses(accountPrincipal.getUserId());
    }

    @GetMapping("/courses/{id}")
    public CourseSummary course(@AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable int id) {
        return dashboardService.getCourse(accountPrincipal.getUserId(), id);
    }

    @GetMapping("/courses/{id}/chapters")
    public List<ChapterSummary> chapters(@AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable int id) {
        return dashboardService.listChapters(accountPrincipal.getUserId(), id);
    }

    @PutMapping("/me/navigation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveNavigation(@AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @Valid @RequestBody NavigationRequest navigationRequest) {
        dashboardService.saveLocation(accountPrincipal.getUserId(), navigationRequest);
    }
}
