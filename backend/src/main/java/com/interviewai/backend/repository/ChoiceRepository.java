package com.interviewai.backend.repository;

import com.interviewai.backend.model.entity.Choice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

// Loads the options displayed and validated during practice.
public interface ChoiceRepository extends JpaRepository<Choice, Integer> {

    // Gets choices for the entire course in one query.
    @Query(
            """
            select c.question.id as questionId, c.text as text from Choice c
            where c.question.chapter.course.id = :courseId and c.text is not null
            order by c.question.id, c.id
            """)
    List<QuestionChoice> findCourseChoices(int courseId);

    // The single-question query also gives the grader the stored display order.
    List<Choice> findByQuestionIdAndTextIsNotNullOrderByIdAsc(int questionId);

    // The projection needs only the question ID and option text.
    interface QuestionChoice {
        int getQuestionId();

        String getText();
    }
}
