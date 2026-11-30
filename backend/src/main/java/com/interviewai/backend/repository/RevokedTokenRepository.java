package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.RevokedToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

public interface RevokedTokenRepository extends JpaRepository<RevokedToken, String> {

    @Transactional
    @Modifying
    @Query("delete from RevokedToken r where r.expiresAt <= :now")
    void deleteExpired(LocalDateTime now);
}
