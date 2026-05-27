package com.newton.teacher_helper.ai;

import com.newton.teacher_helper.ai.AiModelDtos.ResolvedModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiModelServiceTest {

    private AiModelService service;

    @BeforeEach
    void setUp() {
        AiModelProperties properties = new AiModelProperties();
        properties.setAnalysis("gemini-3.1-pro-preview");
        properties.setTranslation("gemini-2.5-flash");
        service = new AiModelService(properties);
    }

    @Test
    void resolveModel_usesAnalysisForGeorgianOutputWhenNotTranslating() {
        ResolvedModel resolved = service.resolveModel(false, null, null);

        assertEquals("gemini-3.1-pro-preview", resolved.modelId());
        assertEquals("analysis", resolved.role());
    }

    @Test
    void resolveModel_usesTranslationOnlyWhenRequired() {
        ResolvedModel resolved = service.resolveModel(true, null, null);

        assertEquals("gemini-2.5-flash", resolved.modelId());
        assertEquals("translation", resolved.role());
    }

    @Test
    void taskRequiresTranslation_detectsExplicitTranslateRequest() {
        assertTrue(service.taskRequiresTranslation("Please translate this passage into Georgian."));
        assertTrue(service.taskRequiresTranslation("გთხოვთ თარგმნოთ ეს ტექსტი."));
    }

    @Test
    void taskRequiresTranslation_doesNotTriggerOnGeorgianOutputAdaptation() {
        assertFalse(service.taskRequiresTranslation(
                "Adapt the text for a student with dyslexia. Output in Georgian."));
        assertFalse(service.taskRequiresTranslation("Create a vocabulary glossary from the material."));
    }
}
