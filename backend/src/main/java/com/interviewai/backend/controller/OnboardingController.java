package com.interviewai.backend.controller;

import com.interviewai.backend.dto.request.OnboardingRequest;
import com.interviewai.backend.dto.response.OnboardingResponse;
import com.interviewai.backend.integration.document.CvTextExtractor;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.OnboardingService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/me/onboarding")
public class OnboardingController {

    private final OnboardingService onboardingService;
    private final CvTextExtractor cvTextExtractor;

    public OnboardingController(OnboardingService onboardingService, CvTextExtractor cvTextExtractor) {
        this.onboardingService = onboardingService;
        this.cvTextExtractor = cvTextExtractor;
    }

    @GetMapping
    public ResponseEntity<OnboardingResponse> preferences(@AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        int userId = accountPrincipal.getUserId();
        return onboardingService.find(userId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public OnboardingResponse save(@AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @Valid @RequestPart("preferences") OnboardingRequest onboardingRequest,
            @RequestPart(value = "cv", required = false) MultipartFile cv) {
        int userId = accountPrincipal.getUserId();
        String cvText = cv == null ? null : cvTextExtractor.extract(cv);
        return onboardingService.save(userId, onboardingRequest, cvText);
    }
}
