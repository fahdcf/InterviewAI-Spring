package com.interviewai.backend.dto.response;

import java.time.Instant;

public record LoginResponse(String accessToken, String tokenType, Instant expiresAt, AccountResponse account) {
}
