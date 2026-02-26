package com.newton.teacher_helper.unit;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * DTOs for unit plan API.
 */
public final class UnitPlanDtos {

    private UnitPlanDtos() {
    }

    public record UnitPlanResponse(
            Long id,
            String title,
            String program,
            String subject,
            String gradeYear,
            String duration,
            UnitPlanStructuredContent structuredContent,
            Long pdfSourceId,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record UnitPlanCreateRequest(
            @NotBlank @Size(max = 255) String title,
            @NotBlank @Size(max = 100) String program,
            @NotBlank @Size(max = 150) String subject,
            @NotBlank @Size(max = 50) String gradeYear,
            @Size(max = 50) String duration,
            UnitPlanStructuredContent structuredContent
    ) {
    }

    public record UnitPlanUpdateRequest(
            @Size(max = 255) String title,
            @Size(max = 100) String program,
            @Size(max = 150) String subject,
            @Size(max = 50) String gradeYear,
            @Size(max = 50) String duration,
            UnitPlanStructuredContent structuredContent
    ) {
    }

    public record UnitPlanUploadResponse(
            Long id,
            String title,
            String message
    ) {
    }

    /**
     * Request to create an assignment from pasted raw text (no PDF).
     */
    public record CreateAssignmentFromTextRequest(
            @Size(max = 255) String title,
            @NotBlank @Size(max = 100_000) String content
    ) {
    }
}
