package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.newton.teacher_helper.adaptation.customprompt.PromptFailureCategory;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class AdaptationDtos {

    private AdaptationDtos() {
    }

    /**
     * High-level source of failure when verification does not pass.
     */
    public enum VerificationFinalFailureType {
        NONE,
        DETERMINISTIC,
        JUDGE,
        JSON_PROTOCOL,
        UNKNOWN
    }

    /**
     * Per-attempt diagnostics for observability (generate/revise vs judge, categories).
     */
    public record VerificationAttemptDiagnostic(
            int attemptNumber,
            String phase,
            boolean passed,
            List<PromptFailureCategory> categories
    ) {
    }

    public record CustomPromptVerificationReport(
            int attempts,
            boolean passed,
            List<String> deterministicIssues,
            List<String> judgeIssues,
            List<String> missingDimensions,
            String lastFeedback,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            List<VerificationAttemptDiagnostic> attemptDiagnostics,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            Map<PromptFailureCategory, Integer> failureCategoryCounts,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            List<PromptFailureCategory> topFailureCategories,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            VerificationFinalFailureType finalFailureType,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            Integer deterministicFailureCount,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            Integer judgeFailureCount
    ) {
        /**
         * Backward-compatible constructor: extended diagnostics are unset until later pipeline commits populate them.
         */
        public CustomPromptVerificationReport(
                int attempts,
                boolean passed,
                List<String> deterministicIssues,
                List<String> judgeIssues,
                List<String> missingDimensions,
                String lastFeedback
        ) {
            this(
                    attempts,
                    passed,
                    deterministicIssues,
                    judgeIssues,
                    missingDimensions,
                    lastFeedback,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null
            );
        }
    }

    public record CustomPromptRequest(
            Long studentProfileId,
            String preferredLanguage,
            String creativityMode,
            @NotEmpty String material,
            @NotEmpty String taskPrompt
    ) {
    }

    public record CustomPromptResponse(
            Long studentProfileId,
            String studentName,
            String preferredLanguage,
            String taskPrompt,
            String generatedContent,
            String errorMessage,
            CustomPromptVerificationReport verificationReport
    ) {
    }

    public record CustomPromptPdfRequest(
            Long studentProfileId,
            String preferredLanguage,
            String taskPrompt,
            @NotEmpty String generatedContent
    ) {
    }

    public record AdaptInternalUnitRequest(
            @NotNull Long unitPlanId,
            @NotEmpty List<Long> studentProfileIds,
            String preferredLanguage
    ) {
    }

    public record AdaptationPreview(
            Long unitPlanId,
            String unitTitle,
            List<Long> studentProfileIds,
            String preferredLanguage,
            String summaryMessage
    ) {
    }

    public record AdaptedActivity(
            String originalActivitySummary,
            String adaptedDescription,
            List<String> supports,
            String timingAdjustments,
            String groupingSuggestions
    ) {
    }

    public record AdaptedAssessment(
            String originalAssessmentSummary,
            String adaptedTaskDescription,
            List<String> formatChanges,
            String timeAccommodations
    ) {
    }

    public record AdaptedUnitPlanResponse(
            Long id,
            Long unitPlanId,
            Long studentProfileId,
            String studentName,
            String preferredLanguage,
            String adaptationSummary,
            String adaptedOverview,
            List<AdaptedActivity> adaptedActivities,
            List<AdaptedAssessment> adaptedAssessments,
            List<String> generalRecommendations,
            String errorMessage,
            Instant createdAt
    ) {
    }

    public record AdaptInternalUnitResponse(
            Long unitPlanId,
            String unitTitle,
            List<AdaptedUnitPlanResponse> adaptations
    ) {
    }
}

