package com.interviewai.backend.dto.response;

import java.util.List;

// A page of records returned by an administration search.
public record AdminPage<T>(
        // Contains the rows for only the requested page.
        List<T> items,
        // Page indices begin at zero.
        int page,
        // The total covers all matching pages so the desktop can enable navigation.
        int total) {}
