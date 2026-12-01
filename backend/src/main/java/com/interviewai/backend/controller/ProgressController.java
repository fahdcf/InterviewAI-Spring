package com.interviewai.backend.controller;

import com.interviewai.backend.dto.request.GoalRequest;
import com.interviewai.backend.dto.response.GoalResponse;
import com.interviewai.backend.dto.response.LeaderboardEntry;
import com.interviewai.backend.dto.response.ProgressSummary;
import com.interviewai.backend.dto.response.QuestResponse;
import com.interviewai.backend.dto.response.QuestClaim;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.ProgressService;
import com.interviewai.backend.service.QuestService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Exposes progress summaries, goals, rankings, and quests.
@RestController
@RequestMapping("/api/v1")
public class ProgressController {

    private final ProgressService progressService;
    private final QuestService questService;

    public ProgressController(ProgressService progressService, QuestService questService) {
        this.progressService = progressService;
        this.questService = questService;
    }

    @GetMapping("/progress")
    public ProgressSummary progress(@AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return progressService.summary(accountPrincipal.getUserId());
    }

    // The ranking is shared by authenticated accounts.
    @GetMapping("/leaderboard")
    public List<LeaderboardEntry> leaderboard() {
        return progressService.leaderboard();
    }

    @GetMapping("/goals")
    public List<GoalResponse> goals(@AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return progressService.goals(accountPrincipal.getUserId());
    }

    // Goal creation validates the requested metric and target.
    @PostMapping("/goals")
    @ResponseStatus(HttpStatus.CREATED)
    public void addGoal(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @Valid @RequestBody GoalRequest goalRequest) {
        progressService.addGoal(accountPrincipal.getUserId(), goalRequest);
    }

    // Only the signed-in account's active goal can be edited.
    @PatchMapping("/goals/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateGoal(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @PathVariable int id,
            @Valid @RequestBody GoalRequest goalRequest) {
        progressService.updateGoal(accountPrincipal.getUserId(), id, goalRequest);
    }

    @DeleteMapping("/goals/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeGoal(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal, @PathVariable int id) {
        progressService.removeGoal(accountPrincipal.getUserId(), id);
    }

    @GetMapping("/quests")
    public List<QuestResponse> quests(@AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return questService.list(accountPrincipal.getUserId());
    }

    // The request ID lets the candidate retry a claim without receiving XP twice.
    @PostMapping("/quests/{type}/claims")
    public QuestClaim claim(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @PathVariable String type,
            @Valid @RequestBody QuestClaimRequest questClaimRequest) {
        return questService.claim(
                accountPrincipal.getUserId(), type, questClaimRequest.requestId().toString());
    }

    public record QuestClaimRequest(@NotNull UUID requestId) {}
}
