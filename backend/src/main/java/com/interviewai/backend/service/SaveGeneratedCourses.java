package com.interviewai.backend.service;

import com.interviewai.backend.integration.ai.GeneratedChapter;
import com.interviewai.backend.integration.ai.GeneratedCourse;
import com.interviewai.backend.integration.ai.GeneratedQuestion;
import com.interviewai.backend.model.entity.Chapter;
import com.interviewai.backend.model.entity.Choice;
import com.interviewai.backend.model.entity.Course;
import com.interviewai.backend.model.entity.InterviewPrep;
import com.interviewai.backend.model.entity.Question;
import com.interviewai.backend.model.entity.UserAccount;
import com.interviewai.backend.repository.ChapterRepository;
import com.interviewai.backend.repository.ChoiceRepository;
import com.interviewai.backend.repository.CourseJobRepository;
import com.interviewai.backend.repository.CourseRepository;
import com.interviewai.backend.repository.InterviewPrepRepository;
import com.interviewai.backend.repository.QuestionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Persists the complete course pair in one transaction.
@Service
public class SaveGeneratedCourses {

    private final CourseRepository courseRepository;
    private final ChapterRepository chapterRepository;
    private final QuestionRepository questionRepository;
    private final ChoiceRepository choiceRepository;
    private final InterviewPrepRepository interviewPrepRepository;
    private final CourseJobRepository courseJobRepository;
    private final AccountService accountService;

    public SaveGeneratedCourses(
            CourseRepository courseRepository,
            ChapterRepository chapterRepository,
            QuestionRepository questionRepository,
            ChoiceRepository choiceRepository,
            InterviewPrepRepository interviewPrepRepository,
            CourseJobRepository courseJobRepository,
            AccountService accountService) {
        this.courseRepository = courseRepository;
        this.chapterRepository = chapterRepository;
        this.questionRepository = questionRepository;
        this.choiceRepository = choiceRepository;
        this.interviewPrepRepository = interviewPrepRepository;
        this.courseJobRepository = courseJobRepository;
        this.accountService = accountService;
    }

    // The account lock coordinates finalization with other writes for the candidate.
    @Transactional
    public void save(
            long jobId, int userId, GeneratedCourse technical, GeneratedCourse softSkills) {
        UserAccount account = accountService.lockActiveAccount(userId);
        int technicalId = insert(userId, technical);
        int softSkillsId = insert(userId, softSkills);
        interviewPrepRepository.save(new InterviewPrep(userId, technicalId, softSkillsId));
        // Open the technical course by default after successful generation.
        account.saveLocation(technicalId, null);

        // Roll back the course pair if the job is no longer running.
        if (courseJobRepository.succeed(jobId, technicalId, softSkillsId) != 1) {
            throw new IllegalStateException("The generation job is no longer running.");
        }
    }

    // Save the course before its chapters, questions, and choices.
    private int insert(int userId, GeneratedCourse generated) {
        Course course = courseRepository.save(new Course(userId, generated.getTitle(), "ACTIVE"));
        for (GeneratedChapter part : generated.getChapters()) {
            Chapter chapter =
                    chapterRepository.save(
                            new Chapter(
                                    course,
                                    part.getNumber(),
                                    part.getName(),
                                    part.getDescription()));
            for (GeneratedQuestion item : part.getQuestions()) {
                Question question =
                        questionRepository.save(
                                new Question(
                                        chapter,
                                        item.getText(),
                                        item.getType(),
                                        item.getAnswer(),
                                        item.getExplanation()));
                for (String choice : item.getChoices()) {
                    choiceRepository.save(new Choice(question, choice));
                }
            }
        }
        return course.getId();
    }
}
