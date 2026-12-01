package com.interviewai.backend.service;

import com.interviewai.backend.dto.request.OnboardingRequest;
import com.interviewai.backend.dto.response.OnboardingResponse;
import com.interviewai.backend.repository.OnboardingCvRepository;
import com.interviewai.backend.repository.OnboardingRepository;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class OnboardingService {

    private final OnboardingRepository onboardingRepository;
    private final OnboardingCvRepository onboardingCvRepository;
    private final AccountService accountService;

    public OnboardingService(OnboardingRepository onboardingRepository,
            OnboardingCvRepository onboardingCvRepository, AccountService accountService) {
        this.onboardingRepository = onboardingRepository;
        this.onboardingCvRepository = onboardingCvRepository;
        this.accountService = accountService;
    }

    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public Optional<OnboardingResponse> find(int userId) {
        return onboardingRepository.find(userId);
    }

    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public OnboardingResponse save(int userId, OnboardingRequest onboardingRequest, String cvText) {
        accountService.lockActiveAccount(userId);
        onboardingRepository.savePreferences(userId, onboardingRequest.getInterviewType(), onboardingRequest.getLanguage(),
                onboardingRequest.getTimeline(), onboardingRequest.getContext().strip(),
                  onboardingRequest.getDescription());
        if (cvText != null) {
            onboardingCvRepository.saveCv(userId, cvText);
        } else if (onboardingRequest.isRemoveCv()) {
            onboardingCvRepository.removeCv(userId);
        }
        return onboardingRepository.find(userId).orElseThrow();
    }
}
