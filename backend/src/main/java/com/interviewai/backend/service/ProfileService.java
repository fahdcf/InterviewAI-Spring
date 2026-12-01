package com.interviewai.backend.service;

import com.interviewai.backend.dto.response.AccountResponse;
import com.interviewai.backend.model.entity.UserAccount;
import com.interviewai.backend.repository.AccountRepository;
import com.interviewai.backend.repository.CourseRepository;
import com.interviewai.backend.repository.FeedbackRepository;
import com.interviewai.backend.repository.ProgressRepository;
import com.interviewai.backend.security.AccountPasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

// Applies authenticated changes to the candidate's account.
@Service
public class ProfileService {

    private final AccountRepository accountRepository;
    private final AccountService accountService;
    private final AccountPasswordEncoder accountPasswordEncoder;
    private final ProgressRepository progressRepository;
    private final FeedbackRepository feedbackRepository;
    private final CourseRepository courseRepository;

    public ProfileService(
            AccountRepository accountRepository,
            AccountService accountService,
            AccountPasswordEncoder accountPasswordEncoder,
            ProgressRepository progressRepository,
            FeedbackRepository feedbackRepository,
            CourseRepository courseRepository) {
        this.accountRepository = accountRepository;
        this.accountService = accountService;
        this.accountPasswordEncoder = accountPasswordEncoder;
        this.progressRepository = progressRepository;
        this.feedbackRepository = feedbackRepository;
        this.courseRepository = courseRepository;
    }

    // Build the response from the same locked account used for the update.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public AccountResponse rename(int userId, String username) {
        UserAccount account = accountService.lockActiveAccount(userId);
        account.rename(username.strip());
        return accountService.responseFor(account);
    }

    // Changing the hash also invalidates tokens issued before the change.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public void changePassword(int userId, String oldPassword, String newPassword) {
        UserAccount account = verifyPassword(userId, oldPassword);
        if (!accountPasswordEncoder.fitsBcrypt(newPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a shorter password.");
        }
        account.changePassword(accountPasswordEncoder.encode(newPassword));
    }

    // Clear dependent learning data before deleting the account.
    @Transactional
    @PreAuthorize("isAuthenticated() and @accountAuthorization.isSelf(principal, #userId)")
    public void deleteAccount(int userId, String password) {
        UserAccount account = verifyPassword(userId, password);
        if (accountService.responseFor(account).isAdministrator()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Administrator account deletion is unavailable.");
        }
        progressRepository.deleteForUser(userId);
        feedbackRepository.deleteByUserOrOwnedCourse(userId);
        courseRepository.deleteByOwner(userId);
        accountRepository.deleteById(userId);
    }

    // Checks the credentials while holding the account lock used by the write.
    private UserAccount verifyPassword(int userId, String password) {
        UserAccount account = accountService.lockActiveAccount(userId);
        if (!accountPasswordEncoder.matches(password, account.getPasswordHash())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "The current password is incorrect.");
        }
        return account;
    }
}
