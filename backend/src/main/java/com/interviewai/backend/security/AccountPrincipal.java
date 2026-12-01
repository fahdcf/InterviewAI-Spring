package com.interviewai.backend.security;

import com.interviewai.backend.model.entity.UserAccount;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

// Adds the account fields used for ownership and token checks to Spring's user object.
public class AccountPrincipal extends User {

    // The stable database identifier is used in self-service checks.
    private final int userId;
    // A token carries the account version that was current at sign-in.
    private final int credentialVersion;

    // Role and permission authorities come from the account details service.
    public AccountPrincipal(UserAccount account, List<GrantedAuthority> authorities) {
        super(
                account.getUsername(),
                account.getPasswordHash() == null ? "" : account.getPasswordHash(),
                account.isActive(),
                true,
                true,
                true,
                authorities);
        this.userId = account.getId();
        this.credentialVersion = account.getCredentialVersion();
    }

    public int getUserId() {
        return userId;
    }

    public int getCredentialVersion() {
        return credentialVersion;
    }
}
