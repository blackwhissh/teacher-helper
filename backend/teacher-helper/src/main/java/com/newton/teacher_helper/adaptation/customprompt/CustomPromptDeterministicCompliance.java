package com.newton.teacher_helper.adaptation.customprompt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic checks applied before the LLM judge (language heuristics, forbidden wrappers, code fences).
 */
public final class CustomPromptDeterministicCompliance {
    private enum Person {
        FIRST,
        SECOND,
        THIRD,
        UNKNOWN
    }

    private CustomPromptDeterministicCompliance() {
    }

    public static String sanitizeForGate(String value, String preferredLanguageNormalized) {
        String text = safeString(value);
        text = stripPoliteWrappers(text, preferredLanguageNormalized);
        text = text.replace("*", "");
        return text.trim();
    }

    public static List<PromptComplianceIssue> issues(String candidate, String preferredLanguageNormalized) {
        List<PromptComplianceIssue> out = new ArrayList<>();
        String text = safeString(candidate);
        String mode = safeString(preferredLanguageNormalized).toUpperCase(Locale.ROOT);
        if (text.length() < 24) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.FORMAT_WRAPPER,
                    "Output too short after sanitization; likely wrapper-only or incomplete content."
            ));
        }

        if (text.contains("```")) {
            out.add(PromptComplianceIssue.of(PromptFailureCategory.FORMAT_WRAPPER, "Contains code fences (```)"));
        }

        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("as an ai") || lower.contains("i am an ai") || lower.contains("language model")) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.FORMAT_WRAPPER,
                    "Contains meta commentary (AI/language model)."
            ));
        }

        if (text.matches("(?is)^\\s*(sure|of course|certainly|absolutely)\\b.*")) {
            out.add(PromptComplianceIssue.of(PromptFailureCategory.FORMAT_WRAPPER, "Starts with a conversational wrapper."));
        }

        // String.matches() is anchored to the full string; use the first non-empty line for "starts with" rules.
        String firstLine = firstNonEmptyLine(text);
        if (firstLine != null) {
            if (firstLine.matches("(?i)\\s*(hello|hi|dear teacher|greetings)\\b.*")) {
                out.add(PromptComplianceIssue.of(PromptFailureCategory.FORMAT_WRAPPER, "Contains greeting at start."));
            }
            if (firstLine.matches("(?u)\\s*(გამარჯობა|მოგესალმებით)\\b.*")) {
                out.add(PromptComplianceIssue.of(PromptFailureCategory.FORMAT_WRAPPER, "Contains Georgian greeting at start."));
            }
            if (firstLine.matches("(?i)\\s*(here is|here's|below is|the adapted|adapted text|final answer)\\b.*")) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.FORMAT_WRAPPER,
                        "Contains explanatory preface at start; output must begin directly with teacher-facing content."
                ));
            }
        }

        // Sign-offs may appear on later lines; allow matching across newlines.
        if (text.matches("(?is).*\\b(let me know|if you have any questions|i hope this helps|if you need anything else)\\b.*")) {
            out.add(PromptComplianceIssue.of(PromptFailureCategory.FORMAT_WRAPPER, "Contains sign-off / closing request."));
        }
        if (text.matches("(?is).*(თუ რაიმე სხვა კითხვა გაქვთ|ვიმედოვნებ).*")) {
            out.add(PromptComplianceIssue.of(PromptFailureCategory.FORMAT_WRAPPER, "Contains Georgian sign-off."));
        }

        if (text.matches("(?is).*\\[(student|learner|name|insert|todo)[^\\]]*].*")) {
            out.add(PromptComplianceIssue.of(PromptFailureCategory.FORMAT_WRAPPER, "Contains unresolved placeholder tokens."));
        }
        if (text.matches("(?is).*\\b(todo|tbd|lorem ipsum)\\b.*")) {
            out.add(PromptComplianceIssue.of(PromptFailureCategory.TASK_FIDELITY, "Contains unresolved TODO/TBD filler."));
        }

        if ("MIXED".equals(mode)) {
            return out;
        }
        if ("KA".equals(mode)) {
            int asciiLetters = countAsciiLetters(text);
            int georgianLetters = countGeorgianLetters(text);
            if (georgianLetters == 0) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.LANGUAGE_TARGET,
                        "Georgian mode selected but no Georgian letters detected."
                ));
            } else {
                int allowedAscii = (int) Math.round(georgianLetters * 0.30) + 10;
                if (asciiLetters > allowedAscii) {
                    out.add(PromptComplianceIssue.of(
                            PromptFailureCategory.LANGUAGE_TARGET,
                            "Georgian mode detected but too much ASCII/English text."
                    ));
                }
            }
        } else {
            int asciiLetters = countAsciiLetters(text);
            int georgianLetters = countGeorgianLetters(text);
            if (asciiLetters == 0 && georgianLetters > 0) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.LANGUAGE_TARGET,
                        "English mode selected but mostly Georgian text detected."
                ));
            }
        }

        return out;
    }

    /**
     * Per-chip structural validators. Runs only when {@code readyMadePromptId} maps to a known chip.
     * Backward-compatible overload: defaults the material type to NARRATIVE.
     *
     * @param rawCandidate      the model output BEFORE asterisk stripping (needed for bold counts).
     * @param sanitizedCandidate the sanitized/stripped candidate used for other checks.
     * @param readyMadePromptId the chip id, nullable.
     */
    public static List<PromptComplianceIssue> chipSpecificIssues(String rawCandidate,
                                                                 String sanitizedCandidate,
                                                                 String readyMadePromptId) {
        return chipSpecificIssues(rawCandidate, sanitizedCandidate, readyMadePromptId, null);
    }

    /**
     * Per-chip structural validators, aware of the teacher-selected material type for chips
     * (currently {@code dyslexiaAdaptation}) whose correct output shape depends on whether the
     * source is narrative, expository, or procedural text.
     *
     * @param rawCandidate      the model output BEFORE asterisk stripping (needed for bold counts).
     * @param sanitizedCandidate the sanitized/stripped candidate used for other checks.
     * @param readyMadePromptId the chip id, nullable.
     * @param materialType      one of NARRATIVE / EXPOSITORY / PROCEDURAL (nullable -> NARRATIVE).
     */
    public static List<PromptComplianceIssue> chipSpecificIssues(String rawCandidate,
                                                                 String sanitizedCandidate,
                                                                 String readyMadePromptId,
                                                                 String materialType) {
        List<PromptComplianceIssue> out = new ArrayList<>();
        if (readyMadePromptId == null || readyMadePromptId.isBlank()) {
            return out;
        }
        String id = readyMadePromptId.trim();
        String raw = safeString(rawCandidate);
        String sanitized = safeString(sanitizedCandidate);
        String type = normalizeMaterialType(materialType);
        switch (id) {
            case "dyslexiaAdaptation" -> {
                switch (type) {
                    case "EXPOSITORY" -> checkDyslexiaAdaptationExpository(raw, sanitized, out);
                    case "PROCEDURAL" -> checkDyslexiaAdaptationProcedural(raw, sanitized, out);
                    default -> checkDyslexiaAdaptation(raw, sanitized, out);
                }
            }
            case "vocabularyGlossary" -> checkVocabularyGlossary(sanitized, out);
            case "stepByStep" -> checkStepByStep(sanitized, out);
            case "alternativeAssessment" -> checkAlternativeAssessment(sanitized, out);
            case "readingGuide" -> checkReadingGuide(sanitized, out);
            case "guidedQuestions" -> checkGuidedQuestions(sanitized, out);
            default -> {
            }
        }
        return out;
    }

    /**
     * Normalizes a nullable/free-form material type to one of NARRATIVE / EXPOSITORY / PROCEDURAL.
     * Unknown or blank values fall back to NARRATIVE (the historical default).
     */
    public static String normalizeMaterialType(String materialType) {
        String t = safeString(materialType).toUpperCase(Locale.ROOT);
        return switch (t) {
            case "EXPOSITORY", "PROCEDURAL" -> t;
            default -> "NARRATIVE";
        };
    }

    private static void checkDyslexiaAdaptation(String raw, String sanitized, List<PromptComplianceIssue> out) {
        int boldRuns = countBoldRuns(raw);
        if (boldRuns < 3) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation: expected at least 3 bold segments (**...**); found " + boldRuns + "."
            ));
        }
        // Reject a leading glossary-style block (a run of "Term | Definition" rows before prose).
        String first = firstNonEmptyLine(sanitized);
        if (first != null && looksLikeGlossaryRow(first)) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation: output begins with a glossary-style row; glossary belongs to the vocabulary chip."
            ));
        }
        // Reject output that converted narrative prose into a numbered list.
        // Guard: only flag when a large fraction of non-empty lines are numbered list items.
        if (isProseConvertedToList(sanitized)) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation: output converted narrative prose into a numbered list. "
                            + "Accessible adaptation must preserve the narrative's prose paragraph structure. "
                            + "Numbered lists are only valid when the source itself is a list or a sequence of steps."
            ));
        }
        dyslexiaNoInventedHeadings(sanitized, out);
    }

    /**
     * Expository variant of the accessible-reading chip (articles, textbook sections, definitions).
     * <p>
     * Unlike the narrative variant, expository source text may legitimately contain its own
     * headings and short lists, and is often written in an impersonal/passive voice. We therefore:
     * keep the "bold present" and "no leading glossary block" checks, but DO NOT reject numbered
     * output or markdown headings, and DO NOT enforce narrative chapter-label rules.
     */
    private static void checkDyslexiaAdaptationExpository(String raw, String sanitized, List<PromptComplianceIssue> out) {
        int minBoldRuns = expositoryMinBoldRuns(sanitized);
        int boldRuns = countBoldRuns(raw);
        if (boldRuns < minBoldRuns) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation (expository): expected at least " + minBoldRuns
                            + " bold segments (**term** / **concept**) for scannable emphasis; found " + boldRuns + "."
            ));
        }
        int minMiniHeadings = expositoryMinMiniHeadings(sanitized);
        int boldOnlyLines = countBoldOnlyLines(raw);
        if (boldOnlyLines < minMiniHeadings) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation (expository): expected at least " + minMiniHeadings
                            + " topic mini-headings as bold-only lines (e.g. **Main idea** on its own line); found " + boldOnlyLines + "."
            ));
        }
        String first = firstNonEmptyLine(sanitized);
        if (first != null && looksLikeGlossaryRow(first)) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation (expository): output begins with a glossary-style row; glossary belongs to the vocabulary chip."
            ));
        }
    }

    /**
     * Procedural variant of the accessible-reading chip (lab steps, homework instructions, recipes,
     * worksheets). Here a numbered/bulleted structure is the CORRECT output, so the rule is inverted:
     * the output must remain a list, not be turned into flowing prose paragraphs.
     */
    private static void checkDyslexiaAdaptationProcedural(String raw, String sanitized, List<PromptComplianceIssue> out) {
        int boldRuns = countBoldRuns(raw);
        if (boldRuns < 3) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation (procedural): expected at least 3 bold segments (**...**) on action verbs/key objects; found " + boldRuns + "."
            ));
        }
        if (isProseInsteadOfList(sanitized)) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "dyslexiaAdaptation (procedural): instructions were turned into flowing prose. "
                            + "Procedural material must stay a numbered or bulleted list with one short action per item."
            ));
        }
    }

    /**
     * Returns true when the text reads as prose rather than a step list: it has enough content lines
     * but fewer than 40% of them are list items (numbered or bulleted). Mirrors the guard used by
     * {@link #isProseConvertedToList(String)} so very short outputs are not falsely flagged.
     */
    static boolean isProseInsteadOfList(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        int total = 0;
        int listItems = 0;
        for (String line : text.split("\\R", -1)) {
            String t = line.strip();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            total++;
            if (t.matches("^\\d{1,2}[\\.)]\\s+.*") || t.matches("^[-*•]\\s+.*")) {
                listItems++;
            }
        }
        return total >= 5 && (double) listItems / total < 0.40;
    }

    /**
     * Dyslexia chip: continuous prose only — no markdown headings or LLM-style chapter labels.
     */
    private static void dyslexiaNoInventedHeadings(String sanitized, List<PromptComplianceIssue> out) {
        if (sanitized == null || sanitized.isBlank()) {
            return;
        }
        for (String line : sanitized.split("\\R", -1)) {
            String t = line.stripLeading();
            if (t.startsWith("#")) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.TASK_FIDELITY,
                        "dyslexiaAdaptation: do not use markdown headings (#); output must be continuous prose paragraphs only."
                ));
                return;
            }
            // Common LLM-added chapter scaffolding (Georgian / English) at line start.
            if (t.matches("(?iu)^თავი\\s*\\d+\\b.*") || t.matches("(?i)^(chapter|part)\\s+\\d+\\b.*")) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.TASK_FIDELITY,
                        "dyslexiaAdaptation: do not add chapter/section labels (e.g. თავი 1, Chapter 1); use continuous prose unless the source already used such labels."
                ));
                return;
            }
        }
    }

    /**
     * Returns true when ≥ 50% of non-empty, non-heading, non-heading lines in the output are numbered list items.
     * Section headings (lines starting with #) and blank lines are excluded from the denominator.
     */
    static boolean isProseConvertedToList(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        int total = 0;
        int numbered = 0;
        for (String line : text.split("\\R", -1)) {
            String t = line.strip();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            total++;
            if (t.matches("^\\d{1,2}[\\.)]\\s+.*")) {
                numbered++;
            }
        }
        // Require at least 5 relevant lines to avoid false positives on very short texts.
        return total >= 5 && (double) numbered / total >= 0.50;
    }

    private static void checkVocabularyGlossary(String sanitized, List<PromptComplianceIssue> out) {
        List<String> rows = glossaryRowLines(sanitized);
        if (rows.size() < 1 || rows.size() > 15) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "vocabularyGlossary: expected 1–15 glossary rows (Term | Definition | Example); found " + rows.size() + "."
            ));
        }
        // Flag very long paragraph-shaped content (a cheap guard against prose narrative instead of rows).
        if (hasLongParagraph(sanitized, 320)) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "vocabularyGlossary: output contains a long prose paragraph; expected tabular rows only."
            ));
        }
    }

    private static void checkStepByStep(String sanitized, List<PromptComplianceIssue> out) {
        int numbered = countNumberedLines(sanitized);
        if (numbered < 8 || numbered > 12) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "stepByStep: expected 8–12 numbered steps; found " + numbered + "."
            ));
        }
        int checks = countCheckMarkers(sanitized);
        if (checks < 2 || checks > 3) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "stepByStep: expected 2–3 '✓ Check:' markers; found " + checks + "."
            ));
        }
    }

    private static void checkAlternativeAssessment(String sanitized, List<PromptComplianceIssue> out) {
        String[] markers = {"[WHAT IS MEASURED]", "[ITEMS]", "[ACCESS NOTES]", "[SUCCESS CRITERIA]"};
        checkLabelledMarkersInOrder(sanitized, markers, "alternativeAssessment", out);
    }

    private static void checkReadingGuide(String sanitized, List<PromptComplianceIssue> out) {
        // Accept either bracketed labels (preferred) or bold-heading labels.
        String[] markers = {"[BEFORE READING]", "[DURING READING]", "[AFTER READING]", "[METACOGNITIVE CHECK]"};
        if (containsAny(sanitized, markers)) {
            checkLabelledMarkersInOrder(sanitized, markers, "readingGuide", out);
            return;
        }
        String[] fallback = {"before reading", "during reading", "after reading", "metacognitive"};
        String lower = sanitized.toLowerCase(Locale.ROOT);
        for (String needle : fallback) {
            if (!lower.contains(needle)) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.TASK_FIDELITY,
                        "readingGuide: missing required section containing '" + needle + "'."
                ));
            }
        }
    }

    private static void checkGuidedQuestions(String sanitized, List<PromptComplianceIssue> out) {
        int numbered = countNumberedLines(sanitized);
        if (numbered < 8 || numbered > 10) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "guidedQuestions: expected 8–10 numbered items; found " + numbered + "."
            ));
        }
        int withFormatLabel = countNumberedLinesWithFormatLabel(sanitized);
        if (numbered > 0 && withFormatLabel < numbered) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.TASK_FIDELITY,
                    "guidedQuestions: every numbered item must include a format label in parentheses (e.g. '(circle one)'). "
                            + withFormatLabel + "/" + numbered + " items include one."
            ));
        }
    }

    private static int countBoldRuns(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\*\\*[^*\\n]{1,80}\\*\\*").matcher(text);
        int c = 0;
        while (m.find()) {
            c++;
        }
        return c;
    }

    /**
     * Lines that contain only a single bold label (topic mini-heading), e.g. {@code **RAM**} or
     * {@code **Primary memory types**} on its own line.
     */
    static int countBoldOnlyLines(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        int c = 0;
        for (String line : text.split("\\R", -1)) {
            if (line.strip().matches("^\\*\\*[^*\\n]{2,80}\\*\\*\\s*$")) {
                c++;
            }
        }
        return c;
    }

    /**
     * Scales minimum bold count with passage length so short excerpts and long textbook sections
     * both get appropriate scannable emphasis without subject-specific rules.
     */
    static int expositoryMinBoldRuns(String text) {
        int nonEmptyLines = countNonEmptyLines(text);
        return Math.max(6, Math.min(14, nonEmptyLines / 2));
    }

    /**
     * At least two topic headings for normal passages; one is enough only for very short output.
     */
    static int expositoryMinMiniHeadings(String text) {
        int nonEmptyLines = countNonEmptyLines(text);
        return nonEmptyLines < 12 ? 1 : 2;
    }

    private static int countNonEmptyLines(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        int c = 0;
        for (String line : text.split("\\R", -1)) {
            if (!line.strip().isEmpty()) {
                c++;
            }
        }
        return c;
    }

    private static boolean looksLikeGlossaryRow(String line) {
        if (line == null) {
            return false;
        }
        String t = line.trim();
        int pipes = 0;
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) == '|') {
                pipes++;
            }
        }
        return pipes >= 2;
    }

    private static List<String> glossaryRowLines(String text) {
        List<String> rows = new ArrayList<>();
        if (text == null) {
            return rows;
        }
        for (String line : text.split("\\R", -1)) {
            String t = line.strip();
            if (t.isEmpty()) {
                continue;
            }
            if (t.startsWith("|") && t.endsWith("|") && t.chars().filter(c -> c == '|').count() >= 3) {
                // Markdown table row like | Term | Def | Example |
                if (t.matches("\\|\\s*-{2,}.*")) {
                    continue; // separator row
                }
                rows.add(t);
            } else if (t.chars().filter(c -> c == '|').count() >= 2) {
                rows.add(t);
            }
        }
        return rows;
    }

    private static boolean hasLongParagraph(String text, int minLength) {
        if (text == null) {
            return false;
        }
        for (String line : text.split("\\R", -1)) {
            if (line.strip().length() >= minLength) {
                return true;
            }
        }
        return false;
    }

    private static int countNumberedLines(String text) {
        if (text == null) {
            return 0;
        }
        int c = 0;
        for (String line : text.split("\\R", -1)) {
            if (line.stripLeading().matches("^\\d{1,2}[\\.)]\\s+.*")) {
                c++;
            }
        }
        return c;
    }

    private static int countNumberedLinesWithFormatLabel(String text) {
        if (text == null) {
            return 0;
        }
        int c = 0;
        java.util.regex.Pattern numbered = java.util.regex.Pattern.compile("^\\s*\\d{1,2}[\\.)]\\s+.*");
        java.util.regex.Pattern paren = java.util.regex.Pattern.compile("\\(([^)]{1,40})\\)");
        for (String line : text.split("\\R", -1)) {
            if (!numbered.matcher(line).matches()) {
                continue;
            }
            if (paren.matcher(line).find()) {
                c++;
            }
        }
        return c;
    }

    private static int countCheckMarkers(String text) {
        if (text == null) {
            return 0;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\u2713\\s*[Cc]heck\\s*:")
                .matcher(text);
        int c = 0;
        while (m.find()) {
            c++;
        }
        return c;
    }

    private static boolean containsAny(String text, String[] needles) {
        if (text == null) {
            return false;
        }
        for (String n : needles) {
            if (text.contains(n)) {
                return true;
            }
        }
        return false;
    }

    private static void checkLabelledMarkersInOrder(String sanitized,
                                                    String[] markers,
                                                    String chipLabel,
                                                    List<PromptComplianceIssue> out) {
        int lastIdx = -1;
        for (String marker : markers) {
            int idx = sanitized.indexOf(marker);
            if (idx < 0) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.TASK_FIDELITY,
                        chipLabel + ": missing required marker " + marker + "."
                ));
                continue;
            }
            if (idx < lastIdx) {
                out.add(PromptComplianceIssue.of(
                        PromptFailureCategory.TASK_FIDELITY,
                        chipLabel + ": marker " + marker + " appears before a previous required marker; sections must be in order."
                ));
            }
            lastIdx = idx;
        }
    }

    public static List<PromptComplianceIssue> pointOfViewIssues(String material, String candidate, String preferredLanguageNormalized) {
        List<PromptComplianceIssue> out = new ArrayList<>();
        String source = safeString(material);
        // Strip the introductory paragraph(s) before the first section heading (###) so that a
        // neutral "This is Akaki's memoir…" introduction does not pollute the person count for
        // the main adapted narrative text.
        String generated = stripIntroductionBeforeFirstHeading(safeString(candidate));
        if (source.isBlank() || generated.isBlank()) {
            return out;
        }
        Person sourcePerson = dominantPerson(source, preferredLanguageNormalized);
        Person generatedPerson = dominantPerson(generated, preferredLanguageNormalized);
        if (sourcePerson == Person.UNKNOWN || generatedPerson == Person.UNKNOWN) {
            return out;
        }
        if (sourcePerson != generatedPerson) {
            out.add(PromptComplianceIssue.of(
                    PromptFailureCategory.POV_MISMATCH,
                    "Narrative point-of-view mismatch: source appears " + sourcePerson.name().toLowerCase(Locale.ROOT)
                            + "-person but output appears " + generatedPerson.name().toLowerCase(Locale.ROOT) + "-person."
            ));
        }
        return out;
    }

    /**
     * If the candidate contains markdown section headings (lines starting with "###" or "##"),
     * drop everything before the first heading so that a neutral introduction block does not
     * skew the dominant-person calculation for the narrative main text.
     * If no heading is present, return the original text unchanged.
     */
    static String stripIntroductionBeforeFirstHeading(String text) {
        if (text == null) {
            return "";
        }
        String[] lines = text.split("\\R", -1);
        for (int i = 0; i < lines.length; i++) {
            String t = lines[i].stripLeading();
            if (t.startsWith("##")) {
                // Rejoin from this heading onwards.
                StringBuilder sb = new StringBuilder();
                for (int j = i; j < lines.length; j++) {
                    if (j > i) {
                        sb.append('\n');
                    }
                    sb.append(lines[j]);
                }
                return sb.toString();
            }
        }
        return text;
    }

    public static List<String> toMessages(List<PromptComplianceIssue> issues) {
        if (issues == null || issues.isEmpty()) {
            return List.of();
        }
        return issues.stream().map(PromptComplianceIssue::message).toList();
    }

    static int countAsciiLetters(String text) {
        int c = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')) {
                c++;
            }
        }
        return c;
    }

    static int countGeorgianLetters(String text) {
        int c = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= '\u10A0' && ch <= '\u10FF') {
                c++;
            }
        }
        return c;
    }

    private static String firstNonEmptyLine(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        for (String line : text.split("\\R", -1)) {
            String t = line.strip();
            if (!t.isEmpty()) {
                return t;
            }
        }
        return null;
    }

    private static String stripPoliteWrappers(String value, String language) {
        String result = value;
        if (result.isBlank()) {
            return result;
        }

        if ("KA".equalsIgnoreCase(safeString(language))) {
            String[] intros = {
                    "გთხოვთ გაითვალისწინოთ, რომ პასუხები მოცემულია ქართულ ენაზე.",
                    "გამარჯობა! მოხარული ვარ, რომ დაგეხმარებით",
                    "გამარჯობა! მოხარული ვარ, რომ დაგეხმარებით ამ კონკრეტული მოსწავლისთვის მასალების ადაპტირებაში."
            };
            for (String intro : intros) {
                result = result.replace(intro, "");
            }

            String[] outros = {
                    "ვიმედოვნებ, ეს დავალებები და რჩევები დაგეხმარებათ! თუ რაიმე სხვა კითხვა გაქვთ, მომწერეთ!",
                    "ვიმედოვნებ, ეს დავალებები და რჩევები დაგეხმარებათ! თუ რაიმე სხვა კითხვა გაქვთ, მოგწერეთ!"
            };
            for (String outro : outros) {
                result = result.replace(outro, "");
            }
        }

        result = result.replaceAll("(?im)^\\s*(hello|hi|dear teacher|greetings)[^\\n]*\\n?", "");
        result = result.replaceAll("(?im)^\\s*(გამარჯობა|მოგესალმებით)[^\\n]*\\n?", "");
        result = result.replaceAll("(?im)\\n?\\s*(i hope this helps[^\\n]*|let me know if you need anything else[^\\n]*|if you have any questions[^\\n]*)\\s*$", "");
        result = result.replaceAll("(?im)\\n?\\s*(ვიმედოვნებ[^\\n]*|თუ რაიმე სხვა კითხვა გაქვთ[^\\n]*)\\s*$", "");

        return result.trim();
    }

    private static String safeString(String value) {
        return value == null ? "" : value.trim();
    }

    private static Person dominantPerson(String text, String preferredLanguageNormalized) {
        String normalized = text.toLowerCase(Locale.ROOT);
        String mode = safeString(preferredLanguageNormalized).toUpperCase(Locale.ROOT);
        int[] counts = ("KA".equals(mode) || countGeorgianLetters(text) > countAsciiLetters(text))
                ? countGeorgianPersons(normalized)
                : countEnglishPersons(normalized);
        int maxIdx = -1;
        int max = 0;
        int ties = 0;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > max) {
                max = counts[i];
                maxIdx = i;
                ties = 1;
            } else if (counts[i] == max && max > 0) {
                ties++;
            }
        }
        if (max < 1 || ties > 1) {
            return Person.UNKNOWN;
        }
        return switch (maxIdx) {
            case 0 -> Person.FIRST;
            case 1 -> Person.SECOND;
            case 2 -> Person.THIRD;
            default -> Person.UNKNOWN;
        };
    }

    private static int[] countEnglishPersons(String text) {
        String[] firstPatterns = {
                "(?<![\\p{L}'])i(?![\\p{L}'])",
                "(?<![\\p{L}'])me(?![\\p{L}'])",
                "(?<![\\p{L}'])my(?![\\p{L}'])",
                "(?<![\\p{L}'])mine(?![\\p{L}'])",
                "(?<![\\p{L}'])we(?![\\p{L}'])",
                "(?<![\\p{L}'])us(?![\\p{L}'])",
                "(?<![\\p{L}'])our(?![\\p{L}'])",
                "(?<![\\p{L}'])ours(?![\\p{L}'])",
                "(?<![\\p{L}'])i'm(?![\\p{L}'])",
                "(?<![\\p{L}'])i'll(?![\\p{L}'])",
                "(?<![\\p{L}'])i've(?![\\p{L}'])",
                "(?<![\\p{L}'])i'd(?![\\p{L}'])",
                "(?<![\\p{L}'])we're(?![\\p{L}'])",
                "(?<![\\p{L}'])we'll(?![\\p{L}'])",
                "(?<![\\p{L}'])we've(?![\\p{L}'])",
                "(?<![\\p{L}'])we'd(?![\\p{L}'])"
        };
        String[] secondPatterns = {
                "(?<![\\p{L}'])you(?![\\p{L}'])",
                "(?<![\\p{L}'])your(?![\\p{L}'])",
                "(?<![\\p{L}'])yours(?![\\p{L}'])",
                "(?<![\\p{L}'])yourself(?![\\p{L}'])",
                "(?<![\\p{L}'])yourselves(?![\\p{L}'])",
                "(?<![\\p{L}'])you're(?![\\p{L}'])",
                "(?<![\\p{L}'])you'll(?![\\p{L}'])",
                "(?<![\\p{L}'])you've(?![\\p{L}'])",
                "(?<![\\p{L}'])you'd(?![\\p{L}'])"
        };
        String[] thirdPatterns = {
                "(?<![\\p{L}'])he(?![\\p{L}'])",
                "(?<![\\p{L}'])him(?![\\p{L}'])",
                "(?<![\\p{L}'])his(?![\\p{L}'])",
                "(?<![\\p{L}'])himself(?![\\p{L}'])",
                "(?<![\\p{L}'])she(?![\\p{L}'])",
                "(?<![\\p{L}'])her(?![\\p{L}'])",
                "(?<![\\p{L}'])hers(?![\\p{L}'])",
                "(?<![\\p{L}'])herself(?![\\p{L}'])",
                "(?<![\\p{L}'])they(?![\\p{L}'])",
                "(?<![\\p{L}'])them(?![\\p{L}'])",
                "(?<![\\p{L}'])their(?![\\p{L}'])",
                "(?<![\\p{L}'])theirs(?![\\p{L}'])",
                "(?<![\\p{L}'])themselves(?![\\p{L}'])",
                "(?<![\\p{L}'])he's(?![\\p{L}'])",
                "(?<![\\p{L}'])he'll(?![\\p{L}'])",
                "(?<![\\p{L}'])he'd(?![\\p{L}'])",
                "(?<![\\p{L}'])she's(?![\\p{L}'])",
                "(?<![\\p{L}'])she'll(?![\\p{L}'])",
                "(?<![\\p{L}'])she'd(?![\\p{L}'])",
                "(?<![\\p{L}'])they're(?![\\p{L}'])",
                "(?<![\\p{L}'])they'll(?![\\p{L}'])",
                "(?<![\\p{L}'])they've(?![\\p{L}'])",
                "(?<![\\p{L}'])they'd(?![\\p{L}'])"
        };
        return new int[]{countRegex(text, firstPatterns), countRegex(text, secondPatterns), countRegex(text, thirdPatterns)};
    }

    private static int[] countGeorgianPersons(String text) {
        String[] firstPatterns = {
                "(?<!\\p{L})მე(?!\\p{L})", "(?<!\\p{L})ჩვენ(?!\\p{L})", "(?<!\\p{L})ჩემი(?!\\p{L})",
                "(?<!\\p{L})ჩემს(?!\\p{L})", "(?<!\\p{L})ჩემ(?!\\p{L})", "(?<!\\p{L})ჩვენი(?!\\p{L})", "(?<!\\p{L})ჩვენს(?!\\p{L})"
        };
        String[] secondPatterns = {
                "(?<!\\p{L})შენ(?!\\p{L})", "(?<!\\p{L})თქვენ(?!\\p{L})", "(?<!\\p{L})შენი(?!\\p{L})",
                "(?<!\\p{L})შენს(?!\\p{L})", "(?<!\\p{L})თქვენი(?!\\p{L})", "(?<!\\p{L})თქვენს(?!\\p{L})"
        };
        String[] thirdPatterns = {
                "(?<!\\p{L})ის(?!\\p{L})", "(?<!\\p{L})ისინი(?!\\p{L})", "(?<!\\p{L})მისი(?!\\p{L})",
                "(?<!\\p{L})მის(?!\\p{L})", "(?<!\\p{L})მას(?!\\p{L})", "(?<!\\p{L})მან(?!\\p{L})",
                "(?<!\\p{L})მათი(?!\\p{L})", "(?<!\\p{L})მათ(?!\\p{L})", "(?<!\\p{L})იმან(?!\\p{L})"
        };
        return new int[]{countRegex(text, firstPatterns), countRegex(text, secondPatterns), countRegex(text, thirdPatterns)};
    }

    private static int countRegex(String text, String[] patterns) {
        int c = 0;
        for (String pattern : patterns) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(pattern, java.util.regex.Pattern.UNICODE_CASE).matcher(text);
            while (m.find()) {
                c++;
            }
        }
        return c;
    }
}
