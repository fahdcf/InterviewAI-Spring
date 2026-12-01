package com.interviewai.backend.security;

import com.interviewai.backend.model.entity.UserAccount;
import com.interviewai.backend.repository.AccountRepository;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// Builds Spring Security identities from stored user accounts.
@Service
public class AccountDetailsService implements UserDetailsService {

    private final AccountRepository accountRepository;

    public AccountDetailsService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    // Password authentication accepts either a username or an email address.
    @Override
    public AccountPrincipal loadUserByUsername(String identifier) {
        UserAccount account =
                accountRepository
                        .findByLogin(identifier)
                        .orElseThrow(() -> new UsernameNotFoundException("Account not found."));
        return principal(account);
    }

    // Check the credential version and load authorities from the same database snapshot.
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<AccountPrincipal> loadForToken(JwtService.TokenClaims tokenClaims) {
        return accountRepository
                .findById(tokenClaims.userId())
                .filter(UserAccount::isActive)
                .filter(
                        account ->
                                account.getCredentialVersion() == tokenClaims.credentialVersion())
                .map(
                        account -> {
                            AccountPrincipal accountPrincipal = principal(account);
                            accountPrincipal.eraseCredentials();
                            return accountPrincipal;
                        });
    }

    // Roles receive Spring Security's role prefix, while permission names stay unchanged.
    private AccountPrincipal principal(UserAccount account) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        for (String role : accountRepository.findRoles(account.getId())) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        for (String permission : accountRepository.findPermissions(account.getId())) {
            authorities.add(new SimpleGrantedAuthority(permission));
        }
        return new AccountPrincipal(account, authorities);
    }
}
