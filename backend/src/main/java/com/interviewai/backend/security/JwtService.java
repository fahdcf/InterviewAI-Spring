package com.interviewai.backend.security;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

// Issues and validates the signed access tokens used by the desktop.
@Service
public class JwtService {

    private static final String CREDENTIAL_VERSION = "credential_version";
    private final JwtEncoder jwtEncoder;
    private final NimbusJwtDecoder nimbusJwtDecoder;
    private final String issuer;
    private final Duration lifetime;

    // Checks the signing configuration before accepting requests.
    public JwtService(
            @Value("${interviewai.jwt.secret}") String secret,
            @Value("${interviewai.jwt.issuer}") String issuer,
            @Value("${interviewai.jwt.expiration-minutes}") long expirationMinutes) {
        byte[] key;
        try {
            key = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException error) {
            throw new IllegalStateException("JWT_SECRET must be valid Base64.");
        }
        if (key.length < 32) {
            throw new IllegalStateException("JWT_SECRET must decode to at least 32 bytes.");
        }
        if (issuer.isBlank() || expirationMinutes < 1) {
            throw new IllegalStateException(
                    "Set a JWT issuer and a positive expiration in minutes.");
        }
        SecretKey signingKey = new SecretKeySpec(key, "HmacSHA256");
        this.jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(signingKey));
        this.nimbusJwtDecoder =
                NimbusJwtDecoder.withSecretKey(signingKey).macAlgorithm(MacAlgorithm.HS256).build();
        this.nimbusJwtDecoder.setJwtValidator(new JwtTimestampValidator(Duration.ZERO));
        this.issuer = issuer;
        this.lifetime = Duration.ofMinutes(expirationMinutes);
    }

    // Includes the account ID and credential version as token claims.
    public Jwt issue(AccountPrincipal accountPrincipal) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .issuer(issuer)
                        .subject(Integer.toString(accountPrincipal.getUserId()))
                        .issuedAt(now)
                        .expiresAt(now.plus(lifetime))
                        .claim(CREDENTIAL_VERSION, accountPrincipal.getCredentialVersion())
                        .build();
        return jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
    }

    // Verifies the token before extracting the claims needed by the authentication filter.
    public TokenClaims validate(String token) {
        Jwt jwt = nimbusJwtDecoder.decode(token);
        Instant issuedAt = jwt.getIssuedAt();
        Instant expiresAt = jwt.getExpiresAt();
        Instant now = Instant.now();
        Object version = jwt.getClaims().get(CREDENTIAL_VERSION);
        if (!issuer.equals(jwt.getClaimAsString("iss"))
                || issuedAt == null
                || issuedAt.isAfter(now)
                || expiresAt == null
                || !expiresAt.isAfter(now)
                || !expiresAt.isAfter(issuedAt)
                || !(version instanceof Integer || version instanceof Long)) {
            throw new JwtException("Invalid access token claims.");
        }
        long credentialVersion = ((Number) version).longValue();
        String subject = jwt.getSubject();
        // V9 tokens cannot be reused after the revocation table is dropped.
        if (subject == null
                || jwt.getClaims().containsKey("jti")
                || credentialVersion < 0
                || credentialVersion > Integer.MAX_VALUE) {
            throw new JwtException("Invalid access token claims.");
        }
        try {
            int userId = Integer.parseInt(subject);
            if (userId > 0 && subject.equals(Integer.toString(userId))) {
                return new TokenClaims(userId, (int) credentialVersion);
            }
        } catch (IllegalArgumentException ignored) {
            // A signed token must still have the expected claim format.
        }
        throw new JwtException("Invalid access token claims.");
    }

    // Only the account fields needed for the database check leave token validation.
    public record TokenClaims(int userId, int credentialVersion) {}
}
