package com.interviewai.backend.dto.response;

import java.util.List;

// Contains account details and learning totals for staff.
public record AdminUser(
        int id,
        String username,
        String email,
        // Staff use this flag to distinguish active and suspended accounts.
        boolean active,
        // The score is aggregated from saved progress.
        long xp,
        int courseCount,
        String joined,
        // A user can have multiple roles even though assigning a role replaces the existing set.
        List<String> roles) {}
