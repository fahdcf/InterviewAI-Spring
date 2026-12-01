package com.interviewai.desktop.api;

import java.io.IOException;

// Reports a backend rejection with a message suitable for the desktop.
public class ApiException extends IOException {

    // The status lets callers distinguish permission problems from sign-in failures.
    private final int status;

    // Keep the backend's message with its HTTP status.
    public ApiException(int status, String message) {
        super(message);
        this.status = status;
    }

    // Controllers use this value to decide whether to return to sign-in.
    public int getStatus() {
        return status;
    }
}
