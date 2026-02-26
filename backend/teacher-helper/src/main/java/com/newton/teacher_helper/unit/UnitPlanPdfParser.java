package com.newton.teacher_helper.unit;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/**
 * Parses unit plan PDFs into structured content.
 * Detects sections, headings, and content; skips Assessment block.
 */
@Component
public class UnitPlanPdfParser {

    private static final Set<String> FOOTER_STRINGS = Set.of(
            "newton free school", "ib myp", "designing digital solutions", "nika kiladze"
    );
    private static final Pattern PAGE_MARKER = Pattern.compile("^\\s*Page \\d+ of \\d+\\s*$");

    private final PdfSectionMappingProperties mapping;

    public UnitPlanPdfParser(PdfSectionMappingProperties mapping) {
        this.mapping = mapping;
    }

    public UnitPlanStructuredContent parse(InputStream inputStream) throws IOException {
        byte[] bytes = inputStream.readAllBytes();
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            String rawText = stripper.getText(document);

            String program = extractProgramFromRawText(rawText);
            List<String> lines = cleanLines(rawText);
            UnitPlanStructuredContent content = parseLines(lines);
            return new UnitPlanStructuredContent(content.title(), content.sections(), program);
        }
    }

    /**
     * Extract program (e.g. "IB MYP") from footer text like "IB MYP Python Software Design (Year 5) Group 1".
     * Footer lines are filtered out of parsed content, so we scan raw text.
     */
    private static String extractProgramFromRawText(String rawText) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(IB\\s+MYP)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(rawText);
        return m.find() ? m.group(1) : null;
    }

    private List<String> cleanLines(String rawText) {
        List<String> result = new ArrayList<>();
        for (String line : rawText.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (PAGE_MARKER.matcher(t).matches()) continue;
            String lower = t.toLowerCase();
            // Do not filter footer strings when this would be the first line - it may be the unit title
            boolean isFooterLike = FOOTER_STRINGS.stream().anyMatch(lower::contains) && t.length() < 80;
            if (isFooterLike && !result.isEmpty()) continue;
            if (t.matches("^[A-Z]{2,4}\\s*$") && t.length() <= 4) continue;
            if (t.matches("^\\d{1,2}/\\d{1,2} Students.*")) continue;
            result.add(t);
        }
        return result;
    }

    private static final Set<String> SUMMARY_METADATA_KEYS = Set.of(
            "subject", "year", "start date", "duration", "key and related concepts"
    );
    /** Duration/value fragments that are not unit titles */
    private static final Set<String> SUMMARY_VALUE_FRAGMENTS = Set.of(
            "weeks", "week", "days", "day", "months", "month", "hours", "hour"
    );
    /** Lines that look like progress/duration indicators, not unit titles */
    private static final java.util.regex.Pattern PROGRESS_PATTERN =
            java.util.regex.Pattern.compile("^\\d+\\s+of\\s+\\d+\\s*(weeks?)?$", Pattern.CASE_INSENSITIVE);

    /**
     * The unit title is the first sentence/line of the whole PDF file.
     * Skips section headers and structural lines.
     */
    private String extractUnitTitleFromFirstLine(List<String> lines) {
        Set<String> sectionNames = new HashSet<>();
        for (String s : mapping.getSections()) {
            sectionNames.add(s.toLowerCase());
        }
        Set<String> skipSet = new HashSet<>();
        for (String s : mapping.getSkipList()) {
            skipSet.add(s.toLowerCase());
        }
        for (String line : lines) {
            String lower = line.toLowerCase().trim();
            if (lower.isEmpty()) continue;
            if (sectionNames.contains(lower) || skipSet.contains(lower)) continue;
            if (SUMMARY_METADATA_KEYS.contains(lower)) continue;
            if (SUMMARY_VALUE_FRAGMENTS.contains(lower)) continue;
            if (PROGRESS_PATTERN.matcher(line.trim()).matches()) continue;
            if (line.trim().matches("^\\d+\\s*$")) continue;
            if (line.trim().length() < 3) continue;
            return normalizeUnitTitle(line);
        }
        return "Untitled Unit Plan";
    }

    private UnitPlanStructuredContent parseLines(List<String> lines) {
        String unitTitle = extractUnitTitleFromFirstLine(lines);
        AtomicReference<String> titleRef = new AtomicReference<>(unitTitle);
        List<UnitPlanStructuredContent.Section> sections = new ArrayList<>();
        Set<String> sectionNames = new HashSet<>();
        for (String s : mapping.getSections()) {
            sectionNames.add(s.toLowerCase());
        }
        Set<String> skipSet = new HashSet<>();
        for (String s : mapping.getSkipList()) {
            skipSet.add(s.toLowerCase());
        }
        Map<String, String> sectionNameByLower = new HashMap<>();
        for (String s : mapping.getSections()) {
            sectionNameByLower.put(s.toLowerCase(), s);
        }

        int i = 0;
        boolean skipping = false;

        while (i < lines.size()) {
            String line = lines.get(i);
            String lineLower = line.toLowerCase();

            if (skipSet.contains(lineLower)) {
                skipping = true;
                i++;
                continue;
            }

            String sectionName = sectionNameByLower.get(lineLower);
            if (sectionName != null) {
                skipping = false;
                String sectionId = toSectionId(sectionName);
                List<String> configuredHeadings = mapping.getHeadingsPerSection()
                        .getOrDefault(sectionName, List.of());

                i++;
                SectionBuilder sectionBuilder = new SectionBuilder(
                        sectionName, sectionId, configuredHeadings, titleRef);

                while (i < lines.size()) {
                    String next = lines.get(i);
                    String nextLower = next.toLowerCase();

                    if (skipSet.contains(nextLower)) {
                        i++;
                        break;
                    }
                    String nextSection = sectionNameByLower.get(nextLower);
                    if (nextSection != null && !nextSection.equals(sectionName)) {
                        // Different section starts – break so outer loop handles it
                        break;
                    }
                    // Same-section match (e.g. "ATL skills" heading in "ATL Skills" section) or no section match: treat as content/heading
                    String matchedHeading = findExactHeading(next, configuredHeadings);
                    if (matchedHeading != null) {
                        sectionBuilder.onHeading(matchedHeading);
                    } else {
                        sectionBuilder.onContent(next);
                    }
                    i++;
                }

                UnitPlanStructuredContent.Section section = sectionBuilder.build();
                if (section != null) {
                    section = transformKeyConceptsDefinition(section);
                    sections.add(section);
                }
                continue;
            }

            i++;
        }

        return new UnitPlanStructuredContent(titleRef.get(), sections);
    }

    /**
     * Strip " Current" suffix from unit title if present.
     */
    private static String normalizeUnitTitle(String line) {
        if (line == null || line.isBlank()) return line;
        return line.replace(" Current", "").replace(" current", "").trim();
    }

    private String findExactHeading(String line, List<String> headings) {
        for (String h : headings) {
            if (line.equalsIgnoreCase(h)) return h;
        }
        return null;
    }

    private String toSectionId(String sectionName) {
        return sectionName.toLowerCase()
                .replace(" and ", "-")
                .replace(" ", "-")
                .replace("(", "")
                .replace(")", "");
    }

    /**
     * Apply Key Concepts transform to all sections of the given content.
     * Call this when loading unit plans so existing saved data displays correctly.
     */
    public static UnitPlanStructuredContent applyKeyConceptsTransform(UnitPlanStructuredContent content) {
        if (content == null || content.sections() == null) return content;
        List<UnitPlanStructuredContent.Section> transformed = new ArrayList<>();
        for (var s : content.sections()) {
            s = transformKeyConceptsDefinition(s);
            s = transformGlobalContextExplorations(s);
            s = transformInquiryQuestions(s);
            transformed.add(s);
        }
        return new UnitPlanStructuredContent(content.title(), transformed, content.program());
    }

    /**
     * Transform Key Concepts Definition (table header) into concept–definition pairs.
     * Extracted text: "Key Concepts Definition" header, then definition "X is the exchange..."
     * Concept is derived from the first word before " is " or " are " in the definition.
     * Cleans duplicate "X " before "Effective X" (e.g. "Communication Effective communication").
     */
    private static UnitPlanStructuredContent.Section transformKeyConceptsDefinition(UnitPlanStructuredContent.Section section) {
        if (section.headings() == null) return section;
        String sid = section.id() != null ? section.id() : "";
        boolean isKeyAndRelated = sid.equals("key-related-concepts") || sid.equals("key-and-related-concepts");
        java.util.regex.Pattern conceptPattern = java.util.regex.Pattern.compile("^([A-Za-z]+)\\s+(?:is|are)\\s+", java.util.regex.Pattern.CASE_INSENSITIVE);
        List<UnitPlanStructuredContent.Heading> newHeadings = new ArrayList<>();
        for (UnitPlanStructuredContent.Heading h : section.headings()) {
            if (!isKeyAndRelated || !"Key Concepts".equals(h.name())) {
                newHeadings.add(h);
                continue;
            }
            List<UnitPlanStructuredContent.Subheading> newSubs = new ArrayList<>();
            boolean transformed = false;

            String headingContent = h.content();
            if (headingContent != null && headingContent.toLowerCase().contains("key concepts definition")) {
                String def = stripFirstLineIfKeyConceptsDefinition(headingContent);
                if (!def.isEmpty()) {
                    java.util.regex.Matcher m = conceptPattern.matcher(def);
                    String concept = m.find() ? capitalize(m.group(1)) : "Definition";
                    String content = def.replaceAll("(?i)" + java.util.regex.Pattern.quote(concept) + "\\s+Effective\\s+" + java.util.regex.Pattern.quote(concept), "Effective " + concept).trim();
                    newSubs.add(0, new UnitPlanStructuredContent.Subheading(concept, content));
                    transformed = true;
                }
            }
            if (h.subheadings() != null) {
                for (UnitPlanStructuredContent.Subheading sh : h.subheadings()) {
                    if ("Key Concepts Definition".equalsIgnoreCase(sh.name()) && sh.content() != null && !sh.content().isBlank()) {
                        String def = sh.content().trim();
                        java.util.regex.Matcher m = conceptPattern.matcher(def);
                        String concept = m.find() ? capitalize(m.group(1)) : "Definition";
                        String content = def.replaceAll("(?i)" + java.util.regex.Pattern.quote(concept) + "\\s+Effective\\s+" + java.util.regex.Pattern.quote(concept), "Effective " + concept).trim();
                        newSubs.add(new UnitPlanStructuredContent.Subheading(concept, content));
                        transformed = true;
                    } else if (!"Key Concepts Definition".equalsIgnoreCase(sh.name())) {
                        newSubs.add(sh);
                    }
                }
            }
            if (transformed) {
                newHeadings.add(new UnitPlanStructuredContent.Heading(h.name(), transformed ? null : h.content(), newSubs));
            } else {
                newHeadings.add(h);
            }
        }
        return new UnitPlanStructuredContent.Section(section.id(), section.name(), section.content(), newHeadings);
    }

    /**
     * Transform Global Context / Global Context Explorations to develop (table headers) into two separate editable fields.
     * Table structure: "Global Context | Explorations to develop" with values like "Personal and cultural expression" and "Creation, Products".
     */
    private static UnitPlanStructuredContent.Section transformGlobalContextExplorations(UnitPlanStructuredContent.Section section) {
        if (section.headings() == null) return section;
        String sid = section.id() != null ? section.id() : "";
        boolean isInquiry = "inquiry".equals(sid);
        List<UnitPlanStructuredContent.Heading> newHeadings = new ArrayList<>();
        for (UnitPlanStructuredContent.Heading h : section.headings()) {
            if (!isInquiry || !"Global Context".equals(h.name())) {
                newHeadings.add(h);
                continue;
            }
            List<UnitPlanStructuredContent.Subheading> newSubs = new ArrayList<>();
            boolean transformed = false;

            String headingContent = h.content();
            if (headingContent != null && headingContent.toLowerCase().contains("global context explorations to develop")) {
                String block = stripHeaderLines(headingContent, "Global Context", "Global Context Explorations to develop");
                if (!block.isEmpty()) {
                    String[] parts = parseGlobalContextTable(block);
                    newSubs.add(new UnitPlanStructuredContent.Subheading("Global Context", parts[0]));
                    newSubs.add(new UnitPlanStructuredContent.Subheading("Explorations to Develop", parts[1]));
                    transformed = true;
                }
            }
            if (h.subheadings() != null) {
                for (UnitPlanStructuredContent.Subheading sh : h.subheadings()) {
                    if ("Global Context Explorations to develop".equalsIgnoreCase(sh.name()) && sh.content() != null && !sh.content().isBlank()) {
                        String[] parts = parseGlobalContextTable(sh.content().trim());
                        newSubs.add(new UnitPlanStructuredContent.Subheading("Global Context", parts[0]));
                        newSubs.add(new UnitPlanStructuredContent.Subheading("Explorations to Develop", parts[1]));
                        transformed = true;
                    } else if (!"Global Context Explorations to develop".equalsIgnoreCase(sh.name())) {
                        newSubs.add(sh);
                    }
                }
            }
            if (transformed) {
                newHeadings.add(new UnitPlanStructuredContent.Heading(h.name(), null, newSubs));
            } else {
                newHeadings.add(h);
            }
        }
        return new UnitPlanStructuredContent.Section(section.id(), section.name(), section.content(), newHeadings);
    }

    /**
     * Transform Inquiry Questions: group questions by type (Factual, Conceptual, Debatable) as subheadings.
     * Input: "Type Inquiry Questions\nFactual What are...\nFactual How do...\nConceptual How does...\nDebatable Should..."
     * Output: Subheadings "Factual", "Conceptual", "Debatable" with their respective questions as content.
     */
    private static UnitPlanStructuredContent.Section transformInquiryQuestions(UnitPlanStructuredContent.Section section) {
        if (section.headings() == null) return section;
        String sid = section.id() != null ? section.id() : "";
        boolean isInquiry = "inquiry".equals(sid);
        List<UnitPlanStructuredContent.Heading> newHeadings = new ArrayList<>();
        for (UnitPlanStructuredContent.Heading h : section.headings()) {
            if (!isInquiry || !"Inquiry Questions".equals(h.name())) {
                newHeadings.add(h);
                continue;
            }
            List<UnitPlanStructuredContent.Subheading> newSubs = new ArrayList<>();
            boolean transformed = false;

            String headingContent = h.content();
            if (headingContent != null && !headingContent.isBlank()) {
                String block = headingContent;
                if (block.toLowerCase().contains("type inquiry questions")) {
                    block = stripHeaderLines(block, "Type Inquiry Questions");
                }
                if (!block.isEmpty()) {
                    Map<String, List<String>> questionsByType = groupQuestionsByType(block);
                    for (String type : List.of("Factual", "Conceptual", "Debatable")) {
                        List<String> questions = questionsByType.getOrDefault(type.toLowerCase(), List.of());
                        if (!questions.isEmpty()) {
                            String content = String.join("\n", questions);
                            newSubs.add(new UnitPlanStructuredContent.Subheading(type, content));
                            transformed = true;
                        }
                    }
                }
            }
            if (h.subheadings() != null) {
                for (UnitPlanStructuredContent.Subheading sh : h.subheadings()) {
                    if ("Type Inquiry Questions".equalsIgnoreCase(sh.name()) && sh.content() != null && !sh.content().isBlank()) {
                        Map<String, List<String>> questionsByType = groupQuestionsByType(sh.content().trim());
                        for (String type : List.of("Factual", "Conceptual", "Debatable")) {
                            List<String> questions = questionsByType.getOrDefault(type.toLowerCase(), List.of());
                            if (!questions.isEmpty()) {
                                String content = String.join("\n", questions);
                                newSubs.add(new UnitPlanStructuredContent.Subheading(type, content));
                                transformed = true;
                            }
                        }
                    } else if (!"Type Inquiry Questions".equalsIgnoreCase(sh.name())) {
                        newSubs.add(sh);
                    }
                }
            }
            if (transformed) {
                newHeadings.add(new UnitPlanStructuredContent.Heading(h.name(), null, newSubs));
            } else {
                newHeadings.add(h);
            }
        }
        return new UnitPlanStructuredContent.Section(section.id(), section.name(), section.content(), newHeadings);
    }

    private static Map<String, List<String>> groupQuestionsByType(String block) {
        Map<String, List<String>> questionsByType = new LinkedHashMap<>();
        questionsByType.put("factual", new ArrayList<>());
        questionsByType.put("conceptual", new ArrayList<>());
        questionsByType.put("debatable", new ArrayList<>());
        String[] lines = block.split("\\r?\\n");
        String currentType = null;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String lower = trimmed.toLowerCase();
            if (lower.startsWith("factual ")) {
                currentType = "factual";
                questionsByType.get(currentType).add(trimmed.substring(8).trim());
            } else if (lower.startsWith("conceptual ")) {
                currentType = "conceptual";
                questionsByType.get(currentType).add(trimmed.substring(11).trim());
            } else if (lower.startsWith("debatable ")) {
                currentType = "debatable";
                questionsByType.get(currentType).add(trimmed.substring(10).trim());
            } else if (currentType != null) {
                questionsByType.get(currentType).add(trimmed);
            }
        }
        return questionsByType;
    }

    private static String stripHeaderLines(String text, String... headers) {
        String[] lines = text.split("\\r?\\n");
        int start = 0;
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            boolean isHeader = false;
            for (String h : headers) {
                if (trimmed.equalsIgnoreCase(h)) {
                    isHeader = true;
                    break;
                }
            }
            if (!isHeader) {
                start = i;
                break;
            }
            start = i + 1;
        }
        if (start >= lines.length) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < lines.length; i++) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(lines[i]);
        }
        return sb.toString().trim();
    }

    /**
     * Parse Global Context table: extracts "Global Context" value and "Explorations to Develop" value.
     * PDF structure: "Creation, Products\nPersonal and cultural\nexpression\nAdditional..."
     * Based on user: Global Context = "Personal and cultural expression", Explorations = "Creation, Products"
     * So first line is Explorations, second+ lines (until "Additional" or "Focus:") are Global Context.
     */
    private static String[] parseGlobalContextTable(String block) {
        String[] lines = block.split("\\r?\\n");
        String explorations = "";
        StringBuilder globalContext = new StringBuilder();
        int i = 0;
        if (i < lines.length) {
            String first = lines[i].trim();
            if (!first.isEmpty() && !first.toLowerCase().startsWith("additional") && !first.toLowerCase().startsWith("focus:")) {
                explorations = first;
                i++;
            }
        }
        while (i < lines.length) {
            String line = lines[i].trim();
            if (line.toLowerCase().startsWith("additional") || line.toLowerCase().startsWith("focus:")) {
                break;
            }
            if (globalContext.length() > 0) globalContext.append(" ");
            globalContext.append(line);
            i++;
        }
        return new String[] {
            globalContext.toString().trim().isEmpty() ? null : globalContext.toString().trim(),
            explorations.isEmpty() ? null : explorations
        };
    }

    private static String stripFirstLineIfKeyConceptsDefinition(String text) {
        String[] lines = text.split("\\r?\\n");
        int start = 0;
        if (lines.length > 0 && lines[0].trim().equalsIgnoreCase("Key Concepts Definition")) {
            start = 1;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < lines.length; i++) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(lines[i]);
        }
        return sb.toString().trim();
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return s.substring(0, 1).toUpperCase() + s.substring(1).toLowerCase();
    }

    private static class SectionBuilder {
        private final String sectionName;
        private final String sectionId;
        private final List<String> configuredHeadings;

        private final StringBuilder contentOnly = new StringBuilder();
        private final List<UnitPlanStructuredContent.Heading> headings = new ArrayList<>();

        private String currentHeadingName;
        private final StringBuilder currentHeadingContent = new StringBuilder();
        private String currentSubheadingName;
        private final StringBuilder currentSubheadingContent = new StringBuilder();
        private final List<UnitPlanStructuredContent.Subheading> currentSubheadings = new ArrayList<>();

        private static final Set<String> KEY_CONCEPTS_SUBHEADINGS = Set.of("communication", "key concepts definition");

        private final AtomicReference<String> titleRef;

        SectionBuilder(String sectionName, String sectionId, List<String> configuredHeadings,
                       AtomicReference<String> titleRef) {
            this.sectionName = sectionName;
            this.sectionId = sectionId;
            this.configuredHeadings = configuredHeadings;
            this.titleRef = titleRef;
        }

        void onHeading(String headingName) {
            flushCurrentHeading();

            currentHeadingName = headingName;
            currentHeadingContent.setLength(0);
            currentSubheadingName = null;
            currentSubheadingContent.setLength(0);
            currentSubheadings.clear();
        }

        void onContent(String line) {
            if (configuredHeadings.isEmpty()) {
                if (contentOnly.length() > 0) contentOnly.append("\n");
                contentOnly.append(line);
                return;
            }

            if (currentHeadingName == null) {
                if (contentOnly.length() > 0) contentOnly.append("\n");
                contentOnly.append(line);
                return;
            }

            boolean treatAsSubheading = false;
            if (sectionName.equals("Key and Related Concepts") && currentHeadingName.equals("Key Concepts")) {
                treatAsSubheading = line.length() <= 50 && KEY_CONCEPTS_SUBHEADINGS.contains(line.toLowerCase());
            }

            if (treatAsSubheading) {
                flushCurrentSubheading();
                currentSubheadingName = line;
                currentSubheadingContent.setLength(0);
            } else if (currentSubheadingName != null) {
                if (currentSubheadingContent.length() > 0) currentSubheadingContent.append("\n");
                currentSubheadingContent.append(line);
            } else {
                if (currentHeadingContent.length() > 0) currentHeadingContent.append("\n");
                currentHeadingContent.append(line);
            }
        }

        private void flushCurrentSubheading() {
            if (currentSubheadingName == null) return;
            String content = currentSubheadingContent.toString().trim();
            if (!content.isEmpty() || "Communication".equalsIgnoreCase(currentSubheadingName)) {
                currentSubheadings.add(new UnitPlanStructuredContent.Subheading(currentSubheadingName, content));
            }
            currentSubheadingName = null;
            currentSubheadingContent.setLength(0);
        }

        private void flushCurrentHeading() {
            if (currentHeadingName == null) return;
            flushCurrentSubheading();

            String content = currentHeadingContent.toString().trim();
            List<UnitPlanStructuredContent.Subheading> subs = currentSubheadings.isEmpty() ? null : new ArrayList<>(currentSubheadings);
            if (!content.isEmpty() || subs != null) {
                headings.add(new UnitPlanStructuredContent.Heading(
                        currentHeadingName,
                        content.isEmpty() ? null : content,
                        subs
                ));
            }
            currentHeadingName = null;
            currentHeadingContent.setLength(0);
            currentSubheadings.clear();
        }

        UnitPlanStructuredContent.Section build() {
            flushCurrentHeading();

            String content = contentOnly.toString().trim();
            List<UnitPlanStructuredContent.Heading> h = headings.isEmpty() ? null : new ArrayList<>(headings);
            return new UnitPlanStructuredContent.Section(
                    sectionId,
                    sectionName,
                    content.isEmpty() ? null : content,
                    h
            );
        }
    }
}
