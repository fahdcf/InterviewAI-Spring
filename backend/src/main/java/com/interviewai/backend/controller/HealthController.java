// Desktop and deployment checks use a lightweight backend probe.
package com.interviewai.backend.controller;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Exposes the public health endpoint used before sign-in.
@RestController
@RequestMapping("/api/v1")
public class HealthController {

    // The probe confirms that the HTTP endpoint is responding.
    @GetMapping("/health")
    public Map<String, String> health() {
        // Return the status shape expected by the desktop connection screen.
        return Map.of("status", "UP");
    }
}
