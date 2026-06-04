package com.newton.teacher_helper.adaptation.customprompt;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.student.StudentProfile;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.ai.chat.client.ChatClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomPromptAgentOrchestratorTest {

    private static final String ANALYSIS_MODEL = "gemini-3.1-pro-preview";
    private static final String TRANSLATION_MODEL = "gemini-2.5-flash";
    private static final String GENERATION_FALLBACK_MODEL = "gemini-2.5-flash";

    @Test
    void passesOnFirstAttemptWhenJudgeReturnsValidPassJson() {
        ChatClient chatClient = mock(ChatClient.class, Answers.RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt().options(any()).system(anyString()).user(anyString()).call().content())
                .thenReturn(
                        "1. Start with a visual checklist.\n2. Model the first question.\n3. Offer independent practice.",
                        "{\"passed\":true,\"judgeIssues\":[],\"missingDimensions\":[],\"lastFeedback\":\"ok\"}"
                );

        CustomPromptAgentOrchestrator orchestrator = new CustomPromptAgentOrchestrator(
                builder, new ObjectMapper(), true, ANALYSIS_MODEL, TRANSLATION_MODEL, GENERATION_FALLBACK_MODEL);
        CustomPromptAgentOrchestrator.HardGateResult result = orchestrator.generateWithHardGate(
                sampleProfile(),
                "EN",
                "strict",
                "Material",
                "Task prompt",
                "Full prompt context",
                "System prompt",
                "corr-1",
                2
        );

        assertNull(result.errorMessage());
        assertNotNull(result.generatedContent());
        assertTrue(result.verificationReport().passed());
        assertEquals(1, result.verificationReport().attempts());
    }

    @Test
    void judgeJsonRepairRecoversWhenInitialJudgeJsonIsInvalid() {
        ChatClient chatClient = mock(ChatClient.class, Answers.RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt().options(any()).system(anyString()).user(anyString()).call().content())
                .thenReturn(
                        "1. Do task in short steps.\n2. Check understanding quickly.",
                        "not-json-response",
                        "{\"passed\":true,\"judgeIssues\":[],\"missingDimensions\":[],\"lastFeedback\":\"repaired\"}"
                );

        CustomPromptAgentOrchestrator orchestrator = new CustomPromptAgentOrchestrator(
                builder, new ObjectMapper(), true, ANALYSIS_MODEL, TRANSLATION_MODEL, GENERATION_FALLBACK_MODEL);
        CustomPromptAgentOrchestrator.HardGateResult result = orchestrator.generateWithHardGate(
                sampleProfile(),
                "EN",
                "strict",
                "Material",
                "Task prompt",
                "Full prompt context",
                "System prompt",
                "corr-2",
                1
        );

        assertTrue(result.verificationReport().passed());
        assertEquals("repaired", result.verificationReport().lastFeedback());
    }

    @Test
    void twoDeterministicFailuresThenRewriteCandidatePasses() {
        ChatClient chatClient = mock(ChatClient.class, Answers.RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt().options(any()).system(anyString()).user(anyString()).call().content())
                .thenReturn(
                        // Two fresh generations with code fences (deterministic fail), then rewrite removes them.
                        "```\nstub\n```\n\n1. Read the text with enough words.\n2. Highlight key words.\n3. Complete practice.",
                        "```\nstub\n```\n\n1. Read again with enough words.\n2. Highlight again.\n3. Practice again.",
                        "1. Read the text.\n2. Highlight key words.\n3. Complete practice.",
                        "{\"passed\":true,\"judgeIssues\":[],\"missingDimensions\":[],\"lastFeedback\":\"ok\"}"
                );

        CustomPromptAgentOrchestrator orchestrator = new CustomPromptAgentOrchestrator(
                builder, new ObjectMapper(), true, ANALYSIS_MODEL, TRANSLATION_MODEL, GENERATION_FALLBACK_MODEL);
        CustomPromptAgentOrchestrator.HardGateResult result = orchestrator.generateWithHardGate(
                sampleProfile(),
                "EN",
                "strict",
                "Material",
                "Task prompt",
                "Full prompt context",
                "System prompt",
                "corr-deterministic-rewrite",
                3
        );

        assertTrue(result.verificationReport().passed());
        assertEquals(3, result.verificationReport().attempts());
    }

    @Test
    void deterministicFailureThenRegenerateWithAppendixThenPasses() {
        ChatClient chatClient = mock(ChatClient.class, Answers.RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt().options(any()).system(anyString()).user(anyString()).call().content())
                .thenReturn(
                        "Hi teacher, here's a plan.", // deterministic fail (greeting)
                        "1. Read the text.\n2. Highlight key words.\n3. Complete practice.",
                        "{\"passed\":true,\"judgeIssues\":[],\"missingDimensions\":[],\"lastFeedback\":\"ok\"}"
                );

        CustomPromptAgentOrchestrator orchestrator = new CustomPromptAgentOrchestrator(
                builder, new ObjectMapper(), true, ANALYSIS_MODEL, TRANSLATION_MODEL, GENERATION_FALLBACK_MODEL);
        CustomPromptAgentOrchestrator.HardGateResult result = orchestrator.generateWithHardGate(
                sampleProfile(),
                "EN",
                "strict",
                "Material",
                "Task prompt",
                "Full prompt context",
                "System prompt",
                "corr-3",
                2
        );

        assertTrue(result.verificationReport().passed());
        assertEquals(2, result.verificationReport().attempts());
    }

    @Test
    void contradictoryJudgeResultWithMissingDimensionsIsForcedToFail() {
        ChatClient chatClient = mock(ChatClient.class, Answers.RETURNS_DEEP_STUBS);
        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt().options(any()).system(anyString()).user(anyString()).call().content())
                .thenReturn(
                        "1. Read the text.\n2. Highlight key words.\n3. Complete practice.",
                        """
                        {
                          "passed": true,
                          "judgeIssues": [],
                          "missingDimensions": ["Visual supports"],
                          "lastFeedback": "The response satisfies all requirements, but visual supports are missing."
                        }
                        """,
                        "1. Add a visual organizer.\n2. Link assessment checklist to each task.",
                        "{\"passed\":true,\"judgeIssues\":[],\"missingDimensions\":[],\"lastFeedback\":\"ok\"}"
                );

        CustomPromptAgentOrchestrator orchestrator = new CustomPromptAgentOrchestrator(
                builder, new ObjectMapper(), true, ANALYSIS_MODEL, TRANSLATION_MODEL, GENERATION_FALLBACK_MODEL);
        CustomPromptAgentOrchestrator.HardGateResult result = orchestrator.generateWithHardGate(
                sampleProfile(),
                "EN",
                "strict",
                "Material",
                "Task prompt",
                "Full prompt context",
                "System prompt",
                "corr-4",
                2
        );

        assertTrue(result.verificationReport().attempts() >= 2);
        assertTrue(result.verificationReport().passed());
        assertFalse(result.verificationReport().missingDimensions().contains("Visual supports"));
    }

    private static StudentProfile sampleProfile() {
        StudentProfile profile = new StudentProfile();
        profile.setPrimaryCondition("ADHD");
        profile.setProgram("IB MYP");
        profile.setGradeYear("Year 7");
        profile.setStrengths("Verbal reasoning");
        profile.setInterests("Technology");
        profile.setLearningStyles("Visual");
        profile.setAccommodations("Extra time");
        profile.setNotesForAi("Needs confidence-building");
        return profile;
    }
}
