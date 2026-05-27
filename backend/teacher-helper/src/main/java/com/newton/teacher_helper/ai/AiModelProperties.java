package com.newton.teacher_helper.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "app.ai.models")
public class AiModelProperties {

    private String analysis = "gemini-3.1-pro-preview";
    private String translation = "gemini-2.5-flash";
    private List<String> availableAnalysis = defaultAvailableAnalysis();
    private List<String> availableTranslation = defaultAvailableTranslation();

    public String getAnalysis() {
        return analysis;
    }

    public void setAnalysis(String analysis) {
        this.analysis = analysis;
    }

    public String getTranslation() {
        return translation;
    }

    public void setTranslation(String translation) {
        this.translation = translation;
    }

    public List<String> getAvailableAnalysis() {
        return availableAnalysis;
    }

    public void setAvailableAnalysis(List<String> availableAnalysis) {
        this.availableAnalysis = availableAnalysis != null ? availableAnalysis : new ArrayList<>();
    }

    public List<String> getAvailableTranslation() {
        return availableTranslation;
    }

    public void setAvailableTranslation(List<String> availableTranslation) {
        this.availableTranslation = availableTranslation != null ? availableTranslation : new ArrayList<>();
    }

    private static List<String> defaultAvailableAnalysis() {
        return List.of(
                "gemini-3.1-pro-preview",
                "gemini-2.5-pro",
                "gemini-2.5-flash"
        );
    }

    private static List<String> defaultAvailableTranslation() {
        return List.of(
                "gemini-2.5-flash",
                "gemini-2.0-flash",
                "gemini-3.1-pro-preview"
        );
    }
}
