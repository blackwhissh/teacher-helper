package com.newton.teacher_helper.ai;

import com.newton.teacher_helper.ai.AiModelDtos.AiModelProfileResponse;
import com.newton.teacher_helper.ai.AiModelDtos.AiModelsCatalogResponse;
import com.newton.teacher_helper.ai.AiModelDtos.ResolvedModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class AiModelService {

    private static final Logger log = LoggerFactory.getLogger(AiModelService.class);

    private static final List<Pattern> TRANSLATION_TASK_PATTERNS = List.of(
            Pattern.compile("\\btranslate\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("\\btranslation\\b", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("\\btranslat(e|ing|ed|ion)\\s+(this|the|following|text|passage|material|document)\\b",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("\\binto\\s+(georgian|english|ქართულ|ინგლისურ)\\b",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("თარგმნ", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("თარგმან", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("გადათარგმნ", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
    );

    private final AiModelProperties properties;

    public AiModelService(AiModelProperties properties) {
        this.properties = properties;
    }

    public AiModelsCatalogResponse getCatalog() {
        return new AiModelsCatalogResponse(
                profile(properties.getAnalysis(), properties.getAvailableAnalysis()),
                profile(properties.getTranslation(), properties.getAvailableTranslation())
        );
    }

    /**
     * Picks the model for a generation run. Adaptation/analysis always uses the analysis model
     * (including when the teacher-facing output is Georgian). The translation model is used only
     * when the task explicitly requires translating text.
     */
    public ResolvedModel resolveModel(boolean requiresTranslation, String analysisOverride, String translationOverride) {
        if (requiresTranslation) {
            String modelId = pickModel(
                    translationOverride,
                    properties.getTranslation(),
                    properties.getAvailableTranslation(),
                    "gemini-2.5-flash"
            );
            return new ResolvedModel(modelId, "translation");
        }
        String modelId = pickModel(
                analysisOverride,
                properties.getAnalysis(),
                properties.getAvailableAnalysis(),
                "gemini-3.1-pro-preview"
        );
        return new ResolvedModel(modelId, "analysis");
    }

    /**
     * Detects whether the teacher task is primarily a translation job (not merely "write output in Georgian").
     */
    public boolean taskRequiresTranslation(String taskPrompt) {
        String task = safeString(taskPrompt);
        if (task.isBlank()) {
            return false;
        }
        for (Pattern pattern : TRANSLATION_TASK_PATTERNS) {
            if (pattern.matcher(task).find()) {
                return true;
            }
        }
        return false;
    }

    private AiModelProfileResponse profile(String defaultModel, List<String> configuredOptions) {
        String normalizedDefault = normalizeModelId(defaultModel);
        List<String> options = normalizeOptions(configuredOptions, normalizedDefault);
        return new AiModelProfileResponse(normalizedDefault, options);
    }

    private String pickModel(String override, String configuredDefault, List<String> allowedOptions, String hardFallback) {
        String defaultModel = normalizeModelId(configuredDefault);
        if (defaultModel.isBlank()) {
            defaultModel = hardFallback;
        }
        List<String> allowed = normalizeOptions(allowedOptions, defaultModel);
        String requested = normalizeModelId(override);
        if (requested.isBlank()) {
            return defaultModel;
        }
        if (allowed.contains(requested)) {
            return requested;
        }
        log.warn("Ignoring unsupported AI model override '{}'; allowed={}", requested, allowed);
        return defaultModel;
    }

    private static List<String> normalizeOptions(List<String> configuredOptions, String defaultModel) {
        Set<String> unique = new LinkedHashSet<>();
        if (configuredOptions != null) {
            for (String option : configuredOptions) {
                String normalized = normalizeModelId(option);
                if (!normalized.isBlank()) {
                    unique.add(normalized);
                }
            }
        }
        if (!defaultModel.isBlank()) {
            unique.add(defaultModel);
        }
        if (unique.isEmpty()) {
            unique.add(defaultModel.isBlank() ? "gemini-2.5-flash" : defaultModel);
        }
        return new ArrayList<>(unique);
    }

    private static String normalizeModelId(String value) {
        return value == null ? "" : value.trim();
    }

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }
}
