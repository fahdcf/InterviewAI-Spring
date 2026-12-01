// CV text is separated from the ordinary onboarding response.
package com.interviewai.backend.model.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// Stores the text extracted from the candidate's uploaded CV.
@Entity
@Table(name = "onboarding_cv")
public class OnboardingCv {

    // The user ID is the primary key, allowing only one saved CV per account.
    @Id
    @Column(name = "user_id")
    private Integer userId;

    // The course generator receives text rather than the uploaded binary.
    @Column(name = "extracted_text", columnDefinition = "text", nullable = false)
    private String extractedText;

    protected OnboardingCv() {}
}
