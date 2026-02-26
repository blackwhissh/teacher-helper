package com.newton.teacher_helper.unit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Configurable mapping for PDF unit plan parsing.
 * Sections and headings follow the validated "Designing Digital Solutions" structure.
 */
@Component
@ConfigurationProperties(prefix = "unit-plan.pdf")
public class PdfSectionMappingProperties {

    /**
     * Section names in document order. Parser detects these as top-level boundaries.
     */
    private List<String> sections = defaultSections();

    /**
     * Headings within each section. Key = section id (e.g. "curriculum"), value = heading texts.
     */
    private Map<String, List<String>> headingsPerSection = defaultHeadingsPerSection();

    /**
     * Lines that start a block to skip entirely (e.g. Assessment).
     */
    private List<String> skipList = defaultSkipList();

    public List<String> getSections() {
        return sections;
    }

    public void setSections(List<String> sections) {
        this.sections = sections != null ? sections : new ArrayList<>();
    }

    public Map<String, List<String>> getHeadingsPerSection() {
        return headingsPerSection;
    }

    public void setHeadingsPerSection(Map<String, List<String>> headingsPerSection) {
        this.headingsPerSection = headingsPerSection != null ? headingsPerSection : new LinkedHashMap<>();
    }

    public List<String> getSkipList() {
        return skipList;
    }

    public void setSkipList(List<String> skipList) {
        this.skipList = skipList != null ? skipList : new ArrayList<>();
    }

    private static List<String> defaultSections() {
        return List.of(
                "Summary",
                "Key and Related Concepts",
                "Inquiry",
                "Curriculum",
                "ATL Skills",
                "Developing IB Learners",
                "Learning Experiences",
                "Reflections"
        );
    }

    private static Map<String, List<String>> defaultHeadingsPerSection() {
        Map<String, List<String>> map = new LinkedHashMap<>();
        map.put("Summary", List.of("Unit Title"));
        map.put("Key and Related Concepts", List.of("Key Concepts", "Related Concept(s)"));
        map.put("Inquiry", List.of("Global Context", "Statement of Inquiry", "Additional Global Contexts and explorations. (Optional)", "Inquiry Questions"));
        map.put("Curriculum", List.of("Aims", "MYP subject group objective(s)", "Content (topics, knowledge, skills)"));
        map.put("ATL Skills", List.of("ATL skills", "Communication", "Self-management", "Thinking"));
        map.put("Developing IB Learners", List.of("IB Learner Profile"));
        map.put("Learning Experiences", List.of("Learning Experiences and Teaching Strategies"));
        map.put("Reflections", List.of("General Reflections", "Prior to studying the unit", "During the unit"));
        return map;
    }

    private static List<String> defaultSkipList() {
        return List.of("Assessment", "Formative Assessment", "Summative Assessment");
    }
}
