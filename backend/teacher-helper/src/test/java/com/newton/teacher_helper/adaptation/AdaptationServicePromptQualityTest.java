package com.newton.teacher_helper.adaptation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedActivity;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedAssessment;
import com.newton.teacher_helper.adaptation.customprompt.CustomPromptAgentOrchestrator;
import com.newton.teacher_helper.ai.AiModelService;
import com.newton.teacher_helper.student.StudentProfile;
import com.newton.teacher_helper.student.StudentProfileRepository;
import com.newton.teacher_helper.unit.UnitPlan;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdaptationServicePromptQualityTest {

    @Test
    void buildPrompt_includesPsychologicalQualityRubric() throws Exception {
        ChatClient.Builder chatBuilder = mock(ChatClient.Builder.class);
        when(chatBuilder.build()).thenReturn(mock(ChatClient.class));

        AdaptationService service = new AdaptationService(
                chatBuilder,
                new ObjectMapper(),
                mock(AdaptedUnitPlanRepository.class),
                mock(StudentProfileRepository.class),
                mock(CustomPromptAgentOrchestrator.class),
                mock(AiModelService.class),
                3,
                0,
                16000,
                14000
        );

        UnitPlan unitPlan = new UnitPlan();
        unitPlan.setTitle("Fractions and ratios");
        unitPlan.setStructuredContentJson("{\"title\":\"Fractions\",\"sections\":[{\"id\":\"lesson-1\",\"title\":\"Lesson 1\",\"content\":\"Intro\"}]}");

        StudentProfile profile = new StudentProfile();
        profile.setPrimaryCondition("ADHD");
        profile.setProgram("IB MYP");
        profile.setGradeYear("Year 7");
        profile.setStrengths("Strong verbal reasoning");
        profile.setInterests("Football and technology");
        profile.setLearningStyles("Visual and kinesthetic");
        profile.setAccommodations("Extended time, visual organizers");
        profile.setNotesForAi("Needs confidence-building tasks");

        Method buildPrompt = AdaptationService.class.getDeclaredMethod(
                "buildPrompt",
                UnitPlan.class,
                StudentProfile.class,
                String.class
        );
        buildPrompt.setAccessible(true);

        String prompt = (String) buildPrompt.invoke(service, unitPlan, profile, "EN");

        assertTrue(prompt.contains("ADAPTATION QUALITY RUBRIC (MUST SATISFY)"));
        assertTrue(prompt.contains("Emotional safety and self-efficacy support"));
        assertTrue(prompt.contains("Silently self-check and revise before producing final JSON"));
    }

    @Test
    void qualityEvaluator_measuresHighQualityAdaptation() {
        AdaptationQualityEvaluator.QualityEvaluation evaluation = AdaptationQualityEvaluator.evaluate(
                "Learner profile adaptation using strengths and interests, with clear objective alignment.",
                "Step-by-step chunked lesson with prior knowledge activation, guided practice, and independent practice. " +
                        "Includes early success, encouragement, and low-stakes retry opportunities in relevant real-life contexts.",
                List.of(new AdaptedActivity(
                        "Solve fraction comparison problems",
                        "Use a worked example model and checklist, then complete numbered steps with visual supports.",
                        List.of("visual organizer", "language support vocabulary bank", "scaffolded sentence starters"),
                        null,
                        null
                )),
                List.of(new AdaptedAssessment(
                        "Written quiz",
                        "Choice-based assessment with oral or written response format changes while preserving learning goals.",
                        List.of("assessment alignment to objective", "success criteria shared in advance"),
                        null
                )),
                List.of("Use culturally inclusive examples and translation support where needed.")
        );

        assertTrue(evaluation.scorePercent() >= 85, "Expected high-quality adaptation score, but got " + evaluation.scorePercent());
        assertTrue(evaluation.missingDimensions().isEmpty(), "Expected no missing dimensions, but got " + evaluation.missingDimensions());
    }
}
