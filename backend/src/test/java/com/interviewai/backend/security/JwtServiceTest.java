package com.interviewai.backend.security;

import com.interviewai.backend.model.entity.UserAccount;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.spec.SecretKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Checks bearer token issuance, validation, and startup settings.
class JwtServiceTest {

    private static final String ISSUER = "test-issuer";
    private static final byte[] KEY =
            "synthetic-key-for-jwt-unit-tests-only"
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private final JwtService jwtService =
            new JwtService(Base64.getEncoder().encodeToString(KEY), ISSUER, 30);

    // The token carries the account ID and version used for each request.
    @Test
    void issuesHs256AccessTokenForStableIdentityAndCredentialVersion() throws Exception {
        var account = new UserAccount("test-user", "synthetic@example.test", "hash");
        ReflectionTestUtils.setField(account, "id", 42);
        ReflectionTestUtils.setField(account, "credentialVersion", 9);
        var jwt = jwtService.issue(new AccountPrincipal(account, List.of()));
        assertEquals(
                "HS256", SignedJWT.parse(jwt.getTokenValue()).getHeader().getAlgorithm().getName());
        assertEquals("42", jwt.getSubject());
        assertEquals(
                Duration.ofMinutes(30), Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()));
        for (String claim :
                List.of(
                        "password",
                        "passwordHash",
                        "username",
                        "email",
                        "roles",
                        "permissions",
                        "jti")) {
            assertFalse(jwt.getClaims().containsKey(claim));
        }
        var tokenClaims = jwtService.validate(jwt.getTokenValue());
        assertEquals(42, tokenClaims.userId());
        assertEquals(9, tokenClaims.credentialVersion());
    }

    // Use synthetic claims to exercise each independent validation rule.
    @Test
    void rejectsExpiredTokensWrongIssuerWrongSignatureAndInvalidClaims() {
        Instant now = Instant.now();
        assertThrows(
                JwtException.class,
                () ->
                        jwtService.validate(
                                sign(
                                        claims().issuedAt(now.minusSeconds(90))
                                                .expiresAt(now.minusSeconds(1)),
                                        KEY)));
        assertThrows(
                JwtException.class,
                () -> jwtService.validate(sign(claims().issuer("another-issuer"), KEY)));
        byte[] anotherKey = KEY.clone();
        anotherKey[0] ^= 1;
        assertThrows(JwtException.class, () -> jwtService.validate(sign(claims(), anotherKey)));
        assertThrows(
                JwtException.class,
                () -> jwtService.validate(sign(claims().subject("username"), KEY)));
        assertThrows(
                JwtException.class,
                () -> jwtService.validate(sign(claims().claim("credential_version", -1), KEY)));
        assertThrows(
                JwtException.class,
                () -> jwtService.validate(sign(claims().claim("credential_version", "9"), KEY)));
        assertThrows(
                JwtException.class,
                () -> jwtService.validate(sign(claims().claims(c -> c.remove("exp")), KEY)));
        assertThrows(
                JwtException.class,
                () -> jwtService.validate(sign(claims().claims(c -> c.remove("iat")), KEY)));
        assertThrows(
                JwtException.class,
                () ->
                        jwtService.validate(
                                sign(claims().claims(c -> c.remove("credential_version")), KEY)));
    }

    // Older tokens must stay invalid after the migration removes individual revocation storage.
    @Test
    void rejectsTheV9TokenFormatAfterRevocationTableRemoval() {
        String oldToken = sign(claims().id(UUID.randomUUID().toString()), KEY);
        assertThrows(JwtException.class, () -> jwtService.validate(oldToken));
    }

    @Test
    void rejectsUnsafeStartupConfiguration() {
        assertThrows(IllegalStateException.class, () -> new JwtService("", ISSUER, 30));
        assertThrows(IllegalStateException.class, () -> new JwtService("not base64!", ISSUER, 30));
        String key = Base64.getEncoder().encodeToString(KEY);
        assertThrows(IllegalStateException.class, () -> new JwtService(key, "", 30));
        assertThrows(IllegalStateException.class, () -> new JwtService(key, ISSUER, 0));
    }

    private JwtClaimsSet.Builder claims() {
        Instant now = Instant.now();
        return JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject("42")
                .issuedAt(now.minusSeconds(5))
                .expiresAt(now.plusSeconds(60))
                .claim("credential_version", 9);
    }

    // Sign test claims independently so validation can be checked with different inputs.
    private String sign(JwtClaimsSet.Builder claims, byte[] key) {
        var nimbusJwtEncoder =
                new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(key, "HmacSHA256")));
        return nimbusJwtEncoder
                .encode(
                        JwtEncoderParameters.from(
                                JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }
}
