package com.newton.teacher_helper.adaptation.customprompt;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PromptComplianceIssueTest {

    @Test
    void failureTaxonomy_containsExpectedStableCategories() {
        EnumSet<PromptFailureCategory> expected = EnumSet.of(
                PromptFailureCategory.FORMAT_WRAPPER,
                PromptFailureCategory.LANGUAGE_TARGET,
                PromptFailureCategory.POV_MISMATCH,
                PromptFailureCategory.TASK_FIDELITY,
                PromptFailureCategory.GROUNDING,
                PromptFailureCategory.RUBRIC_GAP,
                PromptFailureCategory.JSON_PROTOCOL
        );

        assertEquals(expected, EnumSet.allOf(PromptFailureCategory.class));
    }

    @Test
    void constructor_nullSafety_defaultsCategoryAndTrimsMessage() {
        PromptComplianceIssue issue = new PromptComplianceIssue(null, "  issue text  ");

        assertEquals(PromptFailureCategory.TASK_FIDELITY, issue.category());
        assertEquals("issue text", issue.message());
    }

    @Test
    void fromLegacyMessage_nullInput_remainsSafe() {
        PromptComplianceIssue issue = PromptComplianceIssue.fromLegacyMessage(null);

        assertNotNull(issue);
        assertEquals(PromptFailureCategory.TASK_FIDELITY, issue.category());
        assertEquals("", issue.message());
    }

    @Test
    void classifyLegacyMessage_mapsKnownDeterministicMessages() {
        assertEquals(
                PromptFailureCategory.FORMAT_WRAPPER,
                PromptComplianceIssue.classifyLegacyMessage("Contains code fences (```)")
        );
        assertEquals(
                PromptFailureCategory.LANGUAGE_TARGET,
                PromptComplianceIssue.classifyLegacyMessage("Georgian mode detected but too much ASCII/English text.")
        );
        assertEquals(
                PromptFailureCategory.POV_MISMATCH,
                PromptComplianceIssue.classifyLegacyMessage("Narrative point-of-view mismatch: source appears first-person.")
        );
    }

    @Test
    void classifyLegacyMessage_mapsKnownJudgeAndProtocolMessages() {
        assertEquals(
                PromptFailureCategory.JSON_PROTOCOL,
                PromptComplianceIssue.classifyLegacyMessage("Judge JSON parse failure: unexpected token")
        );
        assertEquals(
                PromptFailureCategory.RUBRIC_GAP,
                PromptComplianceIssue.classifyLegacyMessage("Missing dimension: visual supports")
        );
        assertEquals(
                PromptFailureCategory.GROUNDING,
                PromptComplianceIssue.classifyLegacyMessage("Contains unsupported claim not in source material")
        );
    }

    @Test
    void classifyLegacyMessage_unknownMessageFallsBackToTaskFidelity() {
        PromptFailureCategory category = PromptComplianceIssue.classifyLegacyMessage("Output misses part of the requested task.");

        assertTrue(category == PromptFailureCategory.TASK_FIDELITY);
    }
}
