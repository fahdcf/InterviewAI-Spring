// A successful retry can return the original reward receipt.
package com.interviewai.backend.dto.response;

// Receipt returned when a daily or monthly quest reward is claimed.
public record QuestClaim(
        // Identifies the quest whose reward was applied.
        String type,
        // The receipt reports the awarded amount separately from total XP.
        int xpAwarded) {}
