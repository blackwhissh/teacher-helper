package com.newton.teacher_helper.unit;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * Structured content parsed from a unit plan PDF.
 * Sections, headings, and content hierarchy.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record UnitPlanStructuredContent(
        String title,
        List<Section> sections,
        String program
) {
    public UnitPlanStructuredContent(String title, List<Section> sections) {
        this(title, sections, null);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Section(
            String id,
            String name,
            String content,
            List<Heading> headings
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Heading(
            String name,
            String content,
            List<Subheading> subheadings
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Subheading(
            String name,
            String content
    ) {
    }
}
