// The application uses an explicit time zone for calendar-based rules.
package com.interviewai.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

// Centralizes the clock used by backend services.
@Configuration
public class AppClockConfig {

    // Tests can supply their own clock to verify dates and rollover.
    @Bean
    Clock applicationClock(@Value("${interviewai.time-zone}") String timeZone) {
        // Resolve the configured time zone before starting time-based calculations.
        return Clock.system(ZoneId.of(timeZone));
    }
}
