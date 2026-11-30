package com.interviewai.backend.controller;

import com.interviewai.backend.dto.request.LoginRequest;
import com.interviewai.backend.dto.request.RegisterRequest;
import com.interviewai.backend.dto.response.AccountResponse;
import com.interviewai.backend.dto.response.LoginResponse;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.security.JwtService;
import com.interviewai.backend.security.JwtService.TokenClaims;
import com.interviewai.backend.service.AccountService;
import com.interviewai.backend.service.TokenRevocationService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AuthController {

    private final AccountService accounts;
    private final AuthenticationManager authenticationManager;
    private final JwtService tokens;
    private final TokenRevocationService revocations;

    public AuthController(AccountService accounts, AuthenticationManager authenticationManager, JwtService tokens,
            TokenRevocationService revocations) {
        this.accounts = accounts;
        this.authenticationManager = authenticationManager;
        this.tokens = tokens;
        this.revocations = revocations;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse register(@Valid @RequestBody RegisterRequest request) {
        return accounts.register(request);
    }

    @PostMapping("/auth/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest login) {
        var authentication = authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                login.getIdentifier().strip(), login.getPassword()));
        AccountPrincipal principal = (AccountPrincipal) authentication.getPrincipal();
        accounts.upgradeLegacyPassword(principal.getUserId(), login.getPassword());
        AccountResponse account = accounts.getActiveAccount(principal.getUserId());
        Jwt jwt = tokens.issue(principal);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new LoginResponse(jwt.getTokenValue(), "Bearer", jwt.getExpiresAt(), account));
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@CurrentSecurityContext(expression = "authentication.details") TokenClaims token) {
        revocations.revoke(token);
    }

    @GetMapping("/me")
    public AccountResponse currentAccount(@AuthenticationPrincipal AccountPrincipal principal) {
        return accounts.getActiveAccount(principal.getUserId());
    }
}
