// Entry point for the backend process used by the desktop client.
package com.interviewai.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

// Spring starts the backend and enables its scheduled workers.
@SpringBootApplication
@EnableScheduling
public class InterviewAiApplication {

    // The same entry point is used when running the packaged JAR.
    public static void main(String[] args) {
        // Pass launch arguments through to Spring's configuration.
        SpringApplication.run(InterviewAiApplication.class, args);
    }
}
