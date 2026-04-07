package com.newton.teacher_helper.adaptation.customprompt;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic checks applied before the LLM judge (language heuristics, forbidden wrappers, code fences).
 */
public final class CustomPromptDeterministicCompliance {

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
}
