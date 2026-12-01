package com.interviewai.backend.service;

import com.interviewai.backend.integration.ai.CourseGenerationException;
import com.interviewai.backend.integration.ai.CourseGenerator;
import com.interviewai.backend.integration.ai.CourseInput;
import com.interviewai.backend.model.entity.GenerationJob;
import com.interviewai.backend.integration.ai.GeneratedCourse;
import com.interviewai.backend.repository.CourseJobRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

// Builds the technical and soft-skills courses in the background.
@Service
public class CourseGenerationWorker {

    private static final Logger LOG = LoggerFactory.getLogger(CourseGenerationWorker.class);

    private final CourseJobRepository courseJobRepository;
    private final CourseGenerator courseGenerator;
    private final SaveGeneratedCourses saveGeneratedCourses;

    public CourseGenerationWorker(
            CourseJobRepository courseJobRepository,
            CourseGenerator courseGenerator,
            SaveGeneratedCourses saveGeneratedCourses) {
        this.courseJobRepository = courseJobRepository;
        this.courseGenerator = courseGenerator;
        this.saveGeneratedCourses = saveGeneratedCourses;
    }

    // Jobs left running after a restart are marked interrupted.
    @PostConstruct
    void recover() {
        courseJobRepository.recoverInterruptedJobs();
    }

    // Each scheduler pass takes the oldest queued job.
    @Scheduled(fixedDelay = 1000)
    public void processNextJob() {
        courseJobRepository.findFirstByStatusOrderByIdAsc("QUEUED").ifPresent(this::generate);
    }

    private void generate(GenerationJob queued) {
        long id = queued.getId();

        // Claim the job before calling the provider so two workers cannot generate it.
        if (courseJobRepository.start(id) != 1) {
            return;
        }

        try {
            GenerationJob job = courseJobRepository.findById(id).orElseThrow();
            CourseInput courseInput =
                    new CourseInput(
                            job.getInterviewType(),
                            job.getLanguage(),
                            job.getTimeline(),
                            job.getContext(),
                            job.getDescription(),
                            job.getCvText());

            // Call the provider before opening the transaction that saves both courses.
            GeneratedCourse technical =
                    courseGenerator.generate(
                            courseInput,
                            true,
                            step ->
                                    courseJobRepository.saveProgress(
                                            id, step * 6, "Generating the technical course…"));
            GeneratedCourse softSkills =
                    courseGenerator.generate(
                            courseInput,
                            false,
                            step ->
                                    courseJobRepository.saveProgress(
                                            id,
                                            45 + step * 6,
                                            "Generating the soft-skills course…"));

            courseJobRepository.saveProgress(id, 95, "Saving both courses…");
            saveGeneratedCourses.save(id, job.getUserId(), technical, softSkills);
        } catch (CourseGenerationException error) {
            courseJobRepository.stop(id, "FAILED", error.getMessage());
        } catch (InterruptedException error) {
            courseJobRepository.stop(
                    id, "INTERRUPTED", "Generation was interrupted. You can retry.");
            Thread.currentThread().interrupt();
        } catch (RuntimeException error) {
            LOG.error(
                    "Saving or generating course job {} failed ({})",
                    id,
                    error.getClass().getSimpleName());
            courseJobRepository.stop(id, "FAILED", "Could not finish generation. You can retry.");
        }
    }
}
