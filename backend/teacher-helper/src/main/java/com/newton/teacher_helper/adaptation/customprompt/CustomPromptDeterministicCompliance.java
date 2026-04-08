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

    public static List<String> issues(String candidate, String preferredLanguageNormalized) {
        List<String> out = new ArrayList<>();
        String text = safeString(candidate);
        String mode = safeString(preferredLanguageNormalized).toUpperCase(Locale.ROOT);
        if (text.length() < 24) {
            out.add("Output too short after sanitization; likely wrapper-only or incomplete content.");
        }

        if (text.contains("```")) {
            out.add("Contains code fences (```)");
        }

        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("as an ai") || lower.contains("i am an ai") || lower.contains("language model")) {
            out.add("Contains meta commentary (AI/language model).");
        }

        if (text.matches("(?is)^\\s*(sure|of course|certainly|absolutely)\\b.*")) {
            out.add("Starts with a conversational wrapper.");
        }

        // String.matches() is anchored to the full string; use the first non-empty line for "starts with" rules.
        String firstLine = firstNonEmptyLine(text);
        if (firstLine != null) {
            if (firstLine.matches("(?i)\\s*(hello|hi|dear teacher|greetings)\\b.*")) {
                out.add("Contains greeting at start.");
            }
            if (firstLine.matches("(?u)\\s*(გამარჯობა|მოგესალმებით)\\b.*")) {
                out.add("Contains Georgian greeting at start.");
            }
        }

        // Sign-offs may appear on later lines; allow matching across newlines.
        if (text.matches("(?is).*\\b(let me know|if you have any questions|i hope this helps|if you need anything else)\\b.*")) {
            out.add("Contains sign-off / closing request.");
        }
        if (text.matches("(?is).*(თუ რაიმე სხვა კითხვა გაქვთ|ვიმედოვნებ).*")) {
            out.add("Contains Georgian sign-off.");
        }

        if (text.matches("(?is).*\\[(student|learner|name|insert|todo)[^\\]]*].*")) {
            out.add("Contains unresolved placeholder tokens.");
        }

        if ("MIXED".equals(mode)) {
            return out;
        }
        if ("KA".equals(mode)) {
            int asciiLetters = countAsciiLetters(text);
            int georgianLetters = countGeorgianLetters(text);
            if (georgianLetters == 0) {
                out.add("Georgian mode selected but no Georgian letters detected.");
            } else {
                int allowedAscii = (int) Math.round(georgianLetters * 0.30) + 10;
                if (asciiLetters > allowedAscii) {
                    out.add("Georgian mode detected but too much ASCII/English text.");
                }
            }
        } else {
            int asciiLetters = countAsciiLetters(text);
            int georgianLetters = countGeorgianLetters(text);
            if (asciiLetters == 0 && georgianLetters > 0) {
                out.add("English mode selected but mostly Georgian text detected.");
            }
        }

        return out;
    }

    public static List<String> pointOfViewIssues(String material, String candidate, String preferredLanguageNormalized) {
        List<String> out = new ArrayList<>();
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
            out.add("Narrative point-of-view mismatch: source appears " + sourcePerson.name().toLowerCase(Locale.ROOT)
                    + "-person but output appears " + generatedPerson.name().toLowerCase(Locale.ROOT) + "-person.");
        }
        return out;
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
        String normalized = " " + text.toLowerCase(Locale.ROOT) + " ";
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
        String[] first = {" i ", " me ", " my ", " mine ", " we ", " us ", " our ", " ours "};
        String[] second = {" you ", " your ", " yours "};
        String[] third = {" he ", " him ", " his ", " she ", " her ", " hers ", " they ", " them ", " their ", " theirs "};
        return new int[]{countTokens(text, first), countTokens(text, second), countTokens(text, third)};
    }

    private static int[] countGeorgianPersons(String text) {
        String[] first = {" მე ", " ჩემი ", " ჩემ ", " ჩვენ ", " ჩვენი "};
        String[] second = {" შენ ", " შენი ", " შენს ", " თქვენ ", " თქვენი ", " თქვენს "};
        String[] third = {" ის ", " მისი ", " მას ", " მან ", " მათ ", " მათი ", " ისინი "};
        return new int[]{countTokens(text, first), countTokens(text, second), countTokens(text, third)};
    }

    private static int countTokens(String text, String[] tokens) {
        int c = 0;
        for (String token : tokens) {
            int idx = text.indexOf(token);
            while (idx >= 0) {
                c++;
                idx = text.indexOf(token, idx + token.length());
            }
        }
        return c;
    }
}
