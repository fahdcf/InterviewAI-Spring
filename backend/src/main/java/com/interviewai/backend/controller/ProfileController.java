package com.interviewai.backend.controller;

import com.interviewai.backend.dto.response.AccountResponse;
import com.interviewai.backend.security.AccountPrincipal;
import com.interviewai.backend.service.ProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// Handles changes the signed-in user makes to their account.
@RestController
@RequestMapping("/api/v1/me")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    // Returns the account after the username update so the desktop can refresh it.
    @PatchMapping
    public AccountResponse rename(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @Valid @RequestBody RenameRequest renameRequest) {
        return profileService.rename(accountPrincipal.getUserId(), renameRequest.username());
    }

    // The current password is required before a replacement is accepted.
    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @Valid @RequestBody PasswordRequest passwordRequest) {
        profileService.changePassword(
                accountPrincipal.getUserId(),
                passwordRequest.currentPassword(),
                passwordRequest.newPassword());
    }

    // Account deletion uses the authenticated identity and the supplied password.
    @PostMapping("/account-deletion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal AccountPrincipal accountPrincipal,
            @Valid @RequestBody DeleteRequest deleteRequest) {
        profileService.deleteAccount(accountPrincipal.getUserId(), deleteRequest.password());
    }

    public record RenameRequest(
            @NotBlank @Size(max = 100) @Pattern(regexp = "[^@]+") String username) {}

    public record PasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 6, max = 72) String newPassword) {}

    public record DeleteRequest(@NotBlank String password) {}
}
