package com.newton.teacher_helper.adaptation.customprompt;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the deterministic part of the custom-prompt hard gate (no LLM calls).
 * Use these to regression-test gate rules when tuning heuristics.
 */
class CustomPromptDeterministicComplianceTest {

    @Test
    void enMode_cleanTeacherContent_hasNoIssues() {
        String text = "1. Read the paragraph.\n2. Circle two key words.\n3. Match each word to a picture.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(text, "EN");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void enMode_detectsGreetingAtStart() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("Greetings\n\nStep 1: Do X.", "EN");
        assertFalse(issues.isEmpty());
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("greeting")));
    }

    @Test
    void enMode_detectsCodeFence() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("```\nfoo\n```", "EN");
        assertFalse(issues.isEmpty());
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("code fences")));
    }

    @Test
    void enMode_detectsAsAnAi() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("As an AI, here is the adaptation.", "EN");
        assertFalse(issues.isEmpty());
    }

    @Test
    void kaMode_georgianTextPassesRatio() {
        String text = "დავალება:\n1) წაიკითხეთ ტექსტი.\n2) მონიშნეთ მთავარი იდეა.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(text, "KA");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void kaMode_detectsEnglishOnlyOutput() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues("Only English words here for the student.", "KA");
        assertFalse(issues.isEmpty());
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("Georgian")));
    }

    @Test
    void sanitizeForGate_stripsAsterisks() {
        String out = CustomPromptDeterministicCompliance.sanitizeForGate("**Bold** title", "EN");
        assertFalse(out.contains("*"));
    }

    @Test
    void mixedMode_doesNotApplyStrictLanguageRatioChecks() {
        String text = "Use short steps and examples.\n1) წაიკითხეთ ტექსტი.\n2) Match with images.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(text, "MIXED");
        assertTrue(issues.stream().noneMatch(s -> s.message().contains("English mode") || s.message().contains("Georgian mode")));
    }

    @Test
    void detectsUnresolvedPlaceholders() {
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(
                "1. Give [student name] a checklist for reading task.",
                "EN"
        );
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("placeholder")));
    }

    @Test
    void wrapperOnlyAfterSanitize_isRejectedAsTooShort() {
        String sanitized = CustomPromptDeterministicCompliance.sanitizeForGate("Hi teacher", "EN");
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.issues(sanitized, "EN");
        assertTrue(issues.stream().anyMatch(s -> s.message().contains("too short")));
    }

    @Test
    void pointOfViewMismatch_georgianFirstToThird_isDetected() {
        String material = "მე შევირბინე შინ. ვიგდე ახალუხის ჯიბეში ცხელი მჭადის კოკორი.";
        String candidate = "აკაკი შინ შევიდა. მან ჯიბეში ცხელი მჭადი ჩაიდო.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.stream().anyMatch(s -> s.message().toLowerCase().contains("point-of-view mismatch")));
    }

    @Test
    void pointOfViewSame_georgianFirstPerson_hasNoIssue() {
        String material = "მე შევირბინე შინ და ჯიბეში მჭადი ჩავიდე.";
        String candidate = "მე სახლში შევედი და მჭადის კოკორი ჯიბეში ჩავიდე.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void pointOfViewMismatch_englishSecondToThird_isDetected() {
        String material = "You read the text and you underline two key words.";
        String candidate = "He reads the text and underlines two key words.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "EN");
        assertTrue(issues.stream().anyMatch(s -> s.message().toLowerCase().contains("point-of-view mismatch")));
    }

    @Test
    void pointOfView_roleNounsOnly_doNotTriggerMismatch() {
        String material = "You read the text and then you identify the main idea.";
        String candidate = "The student reads the text and identifies the main idea.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "EN");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void pointOfViewSame_englishFirstWithContractions_hasNoIssue() {
        String material = "I'm reading and I've already found the main idea.";
        String candidate = "I'd summarize it and I'll write my answer next.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "EN");
        assertTrue(issues.isEmpty(), issues::toString);
    }

    @Test
    void pointOfViewMismatch_georgianSecondToFirst_isDetected() {
        String material = "შენ წაიკითხე ტექსტი და შენს რვეულში პასუხი დაწერე.";
        String candidate = "მე წავიკითხე ტექსტი და ჩემს რვეულში პასუხი დავწერე.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.stream().anyMatch(s -> s.message().toLowerCase().contains("point-of-view mismatch")));
    }

    @Test
    void pointOfViewSame_georgianThirdPerson_hasNoIssue() {
        String material = "ის კლასში შევიდა და მან სავარჯიშო შეასრულა.";
        String candidate = "ისინი დაბრუნდნენ და მათ დავალება შეასრულეს.";
        List<PromptComplianceIssue> issues = CustomPromptDeterministicCompliance.pointOfViewIssues(material, candidate, "KA");
        assertTrue(issues.isEmpty(), issues::toString);
    }
}
