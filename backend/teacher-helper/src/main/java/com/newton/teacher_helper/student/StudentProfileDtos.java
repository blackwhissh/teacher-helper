package com.newton.teacher_helper.student;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class StudentProfileDtos {

    /** Program must match unit plans: IB MYP, IB PYP, IB DP, Standard. */
    public static final String PROGRAM_PATTERN = "IB (MYP|PYP|DP)|Standard";
    /** Grade/year format as parsed from units: Year 1 through Year 12. */
    public static final String GRADE_YEAR_PATTERN = "Year (1[0-2]|[1-9])";

    private StudentProfileDtos() {
    }

    public record StudentProfileCreateRequest(
            @NotBlank @Size(max = 255) String studentName,
            @NotBlank @Size(max = 100) @Pattern(regexp = PROGRAM_PATTERN, message = "Program must be one of: IB MYP, IB PYP, IB DP, Standard") String program,
            @NotBlank @Size(max = 50) @Pattern(regexp = GRADE_YEAR_PATTERN, message = "Grade/year must be Year 1 to Year 12 (e.g. Year 4)") String gradeYear,
            @NotBlank @Size(max = 255) String primaryCondition,
            String strengths,
            String interests,
            String learningStyles,
            String accommodations,
            String notesForAi,
            @NotNull @Size(max = 10) String preferredLanguage
    ) {
    }

    public record StudentProfileUpdateRequest(
            @NotBlank @Size(max = 255) String studentName,
            @NotBlank @Size(max = 100) @Pattern(regexp = PROGRAM_PATTERN, message = "Program must be one of: IB MYP, IB PYP, IB DP, Standard") String program,
            @NotBlank @Size(max = 50) @Pattern(regexp = GRADE_YEAR_PATTERN, message = "Grade/year must be Year 1 to Year 12 (e.g. Year 4)") String gradeYear,
            @NotBlank @Size(max = 255) String primaryCondition,
            String strengths,
            String interests,
            String learningStyles,
            String accommodations,
            String notesForAi,
            @NotNull @Size(max = 10) String preferredLanguage
    ) {
    }

    public record StudentProfileResponse(
            Long id,
            String studentName,
            String program,
            String gradeYear,
            String primaryCondition,
            String strengths,
            String interests,
            String learningStyles,
            String accommodations,
            String notesForAi,
            String preferredLanguage,
            Long teacherId,
            String schoolId,
            Instant createdAt,
            Instant updatedAt
    ) {
    }
}

