// The progress API returns these rows in ranking order.
package com.interviewai.backend.dto.response;

// Represents a public leaderboard row with a display name and score.
public record LeaderboardEntry(
        // The ranking exposes the username without account contact details.
        String username,
        // The score is the account's aggregated XP.
        long xp) {}
