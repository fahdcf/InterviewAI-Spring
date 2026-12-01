package com.interviewai.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Credentials submitted to the public sign-in endpoint.
public class LoginRequest {

    // Accepts either a username or an email address.
    @NotBlank(message = "Enter your username or email.")
    @Size(max = 255, message = "Enter a valid username or email.")
    private String identifier;

    // The authentication provider verifies this value.
    @NotBlank(message = "Enter your password.")
    private String password;

    public String getIdentifier() {
        return identifier;
    }

    // The service trims the identifier before authentication.
    public void setIdentifier(String identifier) {
        this.identifier = identifier;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}
