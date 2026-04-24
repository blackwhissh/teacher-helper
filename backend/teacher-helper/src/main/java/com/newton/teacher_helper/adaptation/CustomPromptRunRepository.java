package com.newton.teacher_helper.adaptation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CustomPromptRunRepository extends JpaRepository<CustomPromptRun, Long> {
    Optional<CustomPromptRun> findTopByTeacherIdAndCorrelationIdOrderByCreatedAtDesc(Long teacherId, String correlationId);
}
