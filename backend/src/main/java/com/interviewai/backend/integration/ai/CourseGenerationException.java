// The generation worker reports provider failures through the job status.
package com.interviewai.backend.integration.ai;

// Signals that the course generator could not produce usable content.
public class CourseGenerationException extends RuntimeException {

    // Accepts wording the worker can expose in the generation status.
    public CourseGenerationException(String message) {
        // Keep the message available to callers through the exception.
        super(message);
    }
}
