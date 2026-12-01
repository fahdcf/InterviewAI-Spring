package com.interviewai.backend.dto.response;

import java.time.Instant;

// Returns the information the desktop needs for a signed-in session.
public record LoginResponse(
        // The client keeps this bearer credential in memory.
        String accessToken, String tokenType,
                // The token is usable only until this instant unless credentials are invalidated sooner.
                Instant expiresAt,
                // The account data lets the client choose the initial signed-in screen.
                AccountResponse account) {}
