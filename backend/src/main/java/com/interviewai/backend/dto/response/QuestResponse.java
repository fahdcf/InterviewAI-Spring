package com.interviewai.backend.dto.response;

// Represents the state of one quest before a claim.
public record QuestResponse(
        String type,
        // Shows measured progress toward the current target.
        int current,
        int target,
        // The XP value is credited only when a claim succeeds.
        int reward,
        boolean claimed,
        // The server determines when the claim button can be enabled.
        boolean available,
        // The timestamp gives the desktop a boundary for the countdown.
        String resetsAt) {}
