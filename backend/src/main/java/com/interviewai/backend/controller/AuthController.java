package com.interviewai.backend.controller;

import com.interviewai.backend.dto.request.LoginRequest;
import com.interviewai.backend.dto.request.RegisterRequest;
import com.interviewai.backend.dto.response.AccountResponse;
import com.interviewai.backend.dto.response.LoginResponse;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.security.JwtService;
import com.interviewai.backend.service.AccountService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

    private final AccountService accountService;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthController(AccountService accountService,
            AuthenticationManager authenticationManager, JwtService jwtService) {
        this.accountService = accountService;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse register(@Valid @RequestBody RegisterRequest registerRequest) {
        return accountService.register(registerRequest);
    }

    @PostMapping("/auth/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest loginRequest) {
        var authentication = authenticationManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(
                loginRequest.getIdentifier().strip(), loginRequest.getPassword()));
        AccountPrincipal accountPrincipal = (AccountPrincipal) authentication.getPrincipal();
        accountService.upgradeLegacyPassword(accountPrincipal.getUserId(), loginRequest.getPassword());
        AccountResponse accountResponse = accountService.getActiveAccount(accountPrincipal.getUserId());
        Jwt jwt = jwtService.issue(accountPrincipal);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new LoginResponse(jwt.getTokenValue(), "Bearer", jwt.getExpiresAt(), accountResponse));
    }

    @GetMapping("/me")
    public AccountResponse currentAccount(@AuthenticationPrincipal AccountPrincipal accountPrincipal) {
        return accountService.getActiveAccount(accountPrincipal.getUserId());
    }
}
