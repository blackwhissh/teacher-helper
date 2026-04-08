package com.newton.teacher_helper.adaptation;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;

public final class AdaptationDtos {

    private AdaptationDtos() {
    }

    public record CustomPromptVerificationReport(
            int attempts,
            boolean passed,
            List<String> deterministicIssues,
            List<String> judgeIssues,
            List<String> missingDimensions,
            String lastFeedback
    ) {
    }

    public record CustomPromptRequest(
            @NotNull Long studentProfileId,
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
            @NotNull Long studentProfileId,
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

