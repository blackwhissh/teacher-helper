package com.newton.teacher_helper.adaptation.customprompt;

import java.util.Locale;
import java.util.Objects;

/**
 * Typed issue model for prompt verification diagnostics.
 */
public record PromptComplianceIssue(PromptFailureCategory category, String message) {

    public PromptComplianceIssue {
        category = Objects.requireNonNullElse(category, PromptFailureCategory.TASK_FIDELITY);
        message = message == null ? "" : message.trim();
    }

    public static PromptComplianceIssue of(PromptFailureCategory category, String message) {
        return new PromptComplianceIssue(category, message);
    }

    /**
     * Lightweight bridge for existing string-only diagnostics.
     */
    public static PromptComplianceIssue fromLegacyMessage(String legacyMessage) {
        PromptFailureCategory category = classifyLegacyMessage(legacyMessage);
        return new PromptComplianceIssue(category, legacyMessage);
    }

    public static PromptFailureCategory classifyLegacyMessage(String legacyMessage) {
        String normalized = legacyMessage == null ? "" : legacyMessage.toLowerCase(Locale.ROOT);
        if (normalized.isBlank()) {
            return PromptFailureCategory.TASK_FIDELITY;
        }

        if (normalized.contains("json")
                || normalized.contains("parse")
                || normalized.contains("protocol")
                || normalized.contains("schema")) {
            return PromptFailureCategory.JSON_PROTOCOL;
        }

        if (normalized.contains("point-of-view")
                || normalized.contains("narrative point-of-view")
                || normalized.contains("first-person")
                || normalized.contains("second-person")
                || normalized.contains("third-person")) {
            return PromptFailureCategory.POV_MISMATCH;
        }

        if (normalized.contains("georgian mode")
                || normalized.contains("english mode")
                || normalized.contains("language")
                || normalized.contains("georgian letters")
                || normalized.contains("ascii/english")) {
            return PromptFailureCategory.LANGUAGE_TARGET;
        }

        if (normalized.contains("code fences")
                || normalized.contains("conversational wrapper")
                || normalized.contains("greeting")
                || normalized.contains("sign-off")
                || normalized.contains("placeholder")
                || normalized.contains("too short")
                || normalized.contains("meta commentary")) {
            return PromptFailureCategory.FORMAT_WRAPPER;
        }

        if (normalized.contains("not in source")
                || normalized.contains("hallucination")
                || normalized.contains("unsupported claim")
                || normalized.contains("grounding")) {
            return PromptFailureCategory.GROUNDING;
        }

        if (normalized.contains("missing dimension")
                || normalized.contains("rubric")
                || normalized.contains("criterion")
                || normalized.contains("dimension")) {
            return PromptFailureCategory.RUBRIC_GAP;
        }

        return PromptFailureCategory.TASK_FIDELITY;
    }
}
