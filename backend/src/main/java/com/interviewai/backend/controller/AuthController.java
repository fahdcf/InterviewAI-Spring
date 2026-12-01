package com.interviewai.backend.controller;

import com.interviewai.backend.dto.request.LoginRequest;
import com.interviewai.backend.dto.request.RegisterRequest;
import com.interviewai.backend.dto.response.AccountResponse;
import com.interviewai.backend.dto.response.LoginResponse;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// Exposes registration, sign-in, and the signed-in account lookup.
@RestController
@RequestMapping("/api/v1")
public class AuthController {

    private final AccountService accountService;

    public AuthController(AccountService accountService) {
        this.accountService = accountService;
    }

    // Registration responds with the created account without beginning a session.
    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse register(@Valid @RequestBody RegisterRequest registerRequest) {
        return accountService.register(registerRequest);
    }

    // The response includes a bearer token and uses no-store caching.
    @PostMapping("/auth/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest loginRequest) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(accountService.signIn(loginRequest));
    }

    // The lookup uses the identity authenticated by Spring.
    @GetMapping("/me")
    public AccountResponse currentAccount(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return accountService.getActiveAccount(accountPrincipal.getUserId());
    }
}
