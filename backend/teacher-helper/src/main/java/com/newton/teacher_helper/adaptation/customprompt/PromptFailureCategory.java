package com.newton.teacher_helper.adaptation.customprompt;

/**
 * Shared taxonomy for failures detected across deterministic and judge stages.
 */
public enum PromptFailureCategory {
    FORMAT_WRAPPER,
    LANGUAGE_TARGET,
    POV_MISMATCH,
    TASK_FIDELITY,
    GROUNDING,
    RUBRIC_GAP,
    JSON_PROTOCOL
}
