package com.interviewai.backend.security;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Component
public class AccountAuthorization {

    public boolean isSelf(Object principal, int userId) {
        return principal instanceof AccountPrincipal accountPrincipal && accountPrincipal.getUserId() == userId;
    }

    public void checkUserManagement(int userId, List<String> currentRoles, String requestedRole, boolean suspending) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AccountPrincipal accountPrincipal)) {
            throw new AccessDeniedException("An administrator account is required.");
        }
        boolean superAdmin = accountPrincipal.getAuthorities().contains(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"));
        if (!superAdmin && currentRoles.stream().anyMatch(role -> !"CANDIDATE".equals(role))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot manage this staff account.");
        }
        if (accountPrincipal.getUserId() == userId && (suspending || requestedRole != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Change your own access from another administrator account.");
        }
        if (!superAdmin && requestedRole != null && !"CANDIDATE".equals(requestedRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot assign this role.");
        }
    }
}
