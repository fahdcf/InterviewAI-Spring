package com.interviewai.backend.dto.response;

public record AttemptResponse(long id, String status, Integer score, String strengths, String improvements,
                              String explanation, int xpAwarded, String mode, String answer) {
}
