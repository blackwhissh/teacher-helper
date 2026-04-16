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

    public static List<PromptComplianceIssue> pointOfViewIssues(String material, String candidate, String preferredLanguageNormalized) {
        List<PromptComplianceIssue> out = new ArrayList<>();
        String source = safeString(material);
        String generated = safeString(candidate);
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
