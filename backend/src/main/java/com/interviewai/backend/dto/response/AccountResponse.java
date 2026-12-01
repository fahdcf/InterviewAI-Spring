package com.interviewai.backend.dto.response;

import java.util.List;

// Safe account information returned after registration, sign-in, or profile lookup.
public class AccountResponse {

    private final int id;
    private final String username;
    // Accounts may have been created without an email address.
    private final String email;
    // Role names are returned separately from the permissions they grant.
    private final List<String> roles;
    // Effective permissions let the desktop enable specific admin screens.
    private final List<String> permissions;
    // This flag lets the desktop choose between the candidate and admin areas.
    private final boolean administrator;

    public AccountResponse(
            int id,
            String username,
            String email,
            List<String> roles,
            List<String> permissions,
            boolean administrator) {
        this.id = id;
        this.username = username;
        this.email = email;
        this.roles = roles;
        this.permissions = permissions;
        this.administrator = administrator;
    }

    public int getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getEmail() {
        return email;
    }

    public List<String> getRoles() {
        return roles;
    }

    public List<String> getPermissions() {
        return permissions;
    }

    public boolean isAdministrator() {
        return administrator;
    }
}
