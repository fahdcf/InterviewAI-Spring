package com.interviewai.backend.service;

import com.interviewai.backend.dto.request.LoginRequest;
import com.interviewai.backend.dto.request.RegisterRequest;
import com.interviewai.backend.dto.response.AccountResponse;
import com.interviewai.backend.dto.response.LoginResponse;
import com.interviewai.backend.model.entity.Role;
import com.interviewai.backend.model.entity.UserAccount;
import com.interviewai.backend.repository.AccountRepository;
import com.interviewai.backend.repository.RoleRepository;
import com.interviewai.backend.security.AccountPasswordEncoder;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.security.JwtService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// Manages registration, sign-in, and account data shared by the controllers.
@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final AccountPasswordEncoder accountPasswordEncoder;
    private final RoleRepository roleRepository;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AccountService(
            AccountRepository accountRepository,
            AccountPasswordEncoder accountPasswordEncoder,
            RoleRepository roleRepository,
            AuthenticationManager authenticationManager,
            JwtService jwtService) {
        this.accountRepository = accountRepository;
        this.accountPasswordEncoder = accountPasswordEncoder;
        this.roleRepository = roleRepository;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    // New accounts receive the candidate role before the account is saved.
    @Transactional
    public AccountResponse register(RegisterRequest registerRequest) {
        String username = registerRequest.getUsername().strip();
        String email = registerRequest.getEmail();
        if (email != null && email.isBlank()) {
            email = null;
        }
        if (!accountPasswordEncoder.fitsBcrypt(registerRequest.getPassword())) {
            throw new IllegalArgumentException("Use a shorter password.");
        }
        if (email != null && accountRepository.findByLogin(email).isPresent()) {
            throw new DuplicateKeyException("Email already in use.");
        }
        String hash = accountPasswordEncoder.encode(registerRequest.getPassword());
        Role role =
                roleRepository
                        .findByName("CANDIDATE")
                        .orElseThrow(
                                () -> new IllegalStateException("The candidate role is missing."));
        UserAccount account = new UserAccount(username, email, hash);
        account.addRole(role);
        return responseFor(accountRepository.saveAndFlush(account));
    }

    // Verify the credentials before building account data and issuing a token.
    public LoginResponse signIn(LoginRequest loginRequest) {
        Authentication authentication =
                authenticationManager.authenticate(
                        UsernamePasswordAuthenticationToken.unauthenticated(
                                loginRequest.getIdentifier().strip(), loginRequest.getPassword()));
        AccountPrincipal accountPrincipal = (AccountPrincipal) authentication.getPrincipal();
        int userId = accountPrincipal.getUserId();
        upgradeLegacyPassword(userId, loginRequest.getPassword());
        AccountResponse accountResponse = responseFor(findActiveAccount(userId));
        Jwt jwt = jwtService.issue(accountPrincipal);
        return new LoginResponse(
                jwt.getTokenValue(), "Bearer", jwt.getExpiresAt(), accountResponse);
    }

    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public AccountResponse getActiveAccount(int userId) {
        return responseFor(findActiveAccount(userId));
    }

    // The client uses the administrator flag to choose a screen.
    AccountResponse responseFor(UserAccount account) {
        int userId = account.getId();
        List<String> roles = accountRepository.findRoles(userId);
        List<String> permissions = accountRepository.findPermissions(userId);
        boolean administrator =
                roles.contains("SUPER_ADMIN")
                        || permissions.contains("manage_users")
                        || permissions.contains("manage_courses")
                        || permissions.contains("view_analytics");
        return new AccountResponse(
                account.getId(),
                account.getUsername(),
                account.getEmail(),
                roles,
                permissions,
                administrator);
    }

    // Writes that affect one candidate can share this account row lock.
    UserAccount lockActiveAccount(int userId) {
        return accountRepository
                .lockById(userId)
                .filter(UserAccount::isActive)
                .orElseThrow(() -> new BadCredentialsException("Sign in again."));
    }

    // Replace the old hash after sign-in proves the supplied password.
    private void upgradeLegacyPassword(int userId, String password) {
        UserAccount account = findActiveAccount(userId);
        String oldHash = account.getPasswordHash();
        if (accountPasswordEncoder.isLegacyHash(oldHash)
                && accountPasswordEncoder.fitsBcrypt(password)
                && accountPasswordEncoder.matches(password, oldHash)) {
            accountRepository.upgradePasswordHash(
                    userId, oldHash, accountPasswordEncoder.encode(password));
        }
    }

    UserAccount findActiveAccount(int userId) {
        return accountRepository
                .findById(userId)
                .filter(UserAccount::isActive)
                .orElseThrow(() -> new BadCredentialsException("Sign in again."));
    }
}
