// The onboarding service controls when extracted CV text is stored or cleared.
package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.OnboardingCv;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

// Updates the single CV record owned by an account.
public interface OnboardingCvRepository extends JpaRepository<OnboardingCv, Integer> {

    // The upsert handles a first upload and a replacement atomically.
    @Modifying
    @Query(
            value =
                    """
            INSERT INTO onboarding_cv (user_id, extracted_text) VALUES (:userId, :text)
            ON DUPLICATE KEY UPDATE extracted_text = :text
            """,
            nativeQuery = true)
    void saveCv(int userId, String text);

    // An explicit removal deletes the extracted text for that account.
    @Modifying
    @Query("delete from OnboardingCv cv where cv.userId = :userId")
    void removeCv(int userId);
}
