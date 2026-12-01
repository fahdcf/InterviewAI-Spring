package com.interviewai.backend.service;

import com.interviewai.backend.dto.request.OnboardingRequest;
import com.interviewai.backend.dto.response.OnboardingResponse;
import com.interviewai.backend.repository.OnboardingCvRepository;
import com.interviewai.backend.repository.OnboardingRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

// Stores the candidate's interview preferences and optional extracted CV text.
@Service
public class OnboardingService {

    private final OnboardingRepository onboardingRepository;
    private final OnboardingCvRepository onboardingCvRepository;
    private final AccountService accountService;

    public OnboardingService(
            OnboardingRepository onboardingRepository,
            OnboardingCvRepository onboardingCvRepository,
            AccountService accountService) {
        this.onboardingRepository = onboardingRepository;
        this.onboardingCvRepository = onboardingCvRepository;
        this.accountService = accountService;
    }

    // The stored response tells the client whether it has a saved CV.
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public Optional<OnboardingResponse> find(int userId) {
        return onboardingRepository.find(userId);
    }

    // Lock the account while saving preferences and changing any CV text.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public OnboardingResponse save(int userId, OnboardingRequest onboardingRequest, String cvText) {
        // The generation queue reads its inputs from this saved account data.
        accountService.lockActiveAccount(userId);
        onboardingRepository.savePreferences(
                userId,
                onboardingRequest.getInterviewType(),
                onboardingRequest.getLanguage(),
                onboardingRequest.getTimeline(),
                onboardingRequest.getContext().strip(),
                onboardingRequest.getDescription());
        if (cvText != null) {
            onboardingCvRepository.saveCv(userId, cvText);
        } else if (onboardingRequest.isRemoveCv()) {
            onboardingCvRepository.removeCv(userId);
        }
        return onboardingRepository.find(userId).orElseThrow();
    }
}
