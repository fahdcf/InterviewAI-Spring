package com.interviewai.backend.service;

import com.interviewai.backend.model.entity.RevokedToken;
import com.interviewai.backend.repository.RevokedTokenRepository;
import com.interviewai.backend.security.JwtService.TokenClaims;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class TokenRevocationService {

    private final RevokedTokenRepository revokedTokens;
    private final AccountService accounts;

    public TokenRevocationService(RevokedTokenRepository revokedTokens, AccountService accounts) {
        this.revokedTokens = revokedTokens;
        this.accounts = accounts;
    }

    @PreAuthorize("isAuthenticated() and authentication.details == #token")
    @Transactional
    public void revoke(TokenClaims token) {
        // Serialize logout requests for this account so revoking the same token twice is safe.
        accounts.lockActiveAccount(token.userId());
        revokedTokens.save(new RevokedToken(token.tokenId(), LocalDateTime.ofInstant(token.expiresAt(), ZoneOffset.UTC)));
    }

    @Scheduled(fixedDelay = 3_600_000)
    void removeExpiredTokens() {
        revokedTokens.deleteExpired(LocalDateTime.now(ZoneOffset.UTC));
    }
}
