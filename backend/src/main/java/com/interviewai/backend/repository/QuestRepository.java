// Quest claims store a receipt used when the client retries.
package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.QuestClaimRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// Persists completed reward claims.
public interface QuestRepository
        // The service saves the claim in the same transaction as its XP event.
        extends JpaRepository<QuestClaimRecord, Long> {

    // The retry lookup prevents one candidate from reading another's receipt.
    Optional<QuestClaimRecord> findByUserIdAndRequestId(int userId, String requestId);
}
