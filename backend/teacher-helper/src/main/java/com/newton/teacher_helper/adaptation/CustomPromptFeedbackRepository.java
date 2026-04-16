package com.newton.teacher_helper.adaptation;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomPromptFeedbackRepository extends JpaRepository<CustomPromptFeedback, Long> {
}
