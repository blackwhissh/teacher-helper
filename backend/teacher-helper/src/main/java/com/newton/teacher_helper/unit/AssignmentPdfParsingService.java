package com.newton.teacher_helper.unit;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses standalone assignment PDFs into a minimal {@link UnitPlanStructuredContent}
 * so that the existing adaptation pipeline can be reused.
 *
 * The goal is to:
 * - Detect a reasonable title
 * - Infer program, subject and grade/year from common footer/header lines
 * - Capture the full assignment text as a single "Assignment" section
 */
@Service
public class AssignmentPdfParsingService {

    private static final Pattern PAGE_MARKER = Pattern.compile("^\\s*Page \\d+ of \\d+\\s*$", Pattern.CASE_INSENSITIVE);

    /**
     * Matches lines like: "IB MYP Python Software Design (Year 5) Group 1"
     */
    private static final Pattern PROGRAM_LINE = Pattern.compile(
            "(IB\\s+MYP)(?:\\s+([^\\(\\n]+))?(?:\\s*\\((Year\\s+\\d+)\\))?",
            Pattern.CASE_INSENSITIVE
    );

    public AssignmentPdfParsingResult parse(InputStream inputStream) throws IOException {
        byte[] bytes = inputStream.readAllBytes();
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            String rawText = stripper.getText(document);

            List<String> lines = cleanLines(rawText);
            String title = extractTitle(lines);
            String body = extractBodyText(lines, title);
            Metadata meta = extractMetadata(rawText);

            UnitPlanStructuredContent.Section assignmentSection = new UnitPlanStructuredContent.Section(
                    "assignment",
                    "Assignment",
                    body.isBlank() ? null : body,
                    null
            );
            UnitPlanStructuredContent structuredContent = new UnitPlanStructuredContent(
                    title,
                    List.of(assignmentSection),
                    meta.program
            );

            return new AssignmentPdfParsingResult(
                    structuredContent,
                    meta.program,
                    meta.subject,
                    meta.gradeYear
            );
        }
    }

    private static List<String> cleanLines(String rawText) {
        List<String> result = new ArrayList<>();
        for (String line : rawText.split("\n")) {
            String t = line.trim();
            if (t.isEmpty()) continue;
            if (PAGE_MARKER.matcher(t).matches()) continue;
            // Drop common footer fragments
            String lower = t.toLowerCase();
            if (lower.contains("newton free school")) continue;
            if (lower.matches("^--\\s*\\d+\\s+of\\s+\\d+\\s*--$")) continue;
            result.add(t);
        }
        return result;
    }

    private static String extractTitle(List<String> lines) {
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            // Skip standalone dates or numbers like "NOV", "27"
            if (trimmed.matches("^[A-Z]{3,}$")) continue;
            if (trimmed.matches("^\\d{1,2}$")) continue;
            if (trimmed.length() < 3) continue;
            return trimmed;
        }
        return "Assignment";
    }

    private static String extractBodyText(List<String> lines, String title) {
        StringBuilder sb = new StringBuilder();
        boolean pastTitle = false;
        for (String line : lines) {
            if (!pastTitle) {
                if (line.trim().equals(title)) {
                    pastTitle = true;
                }
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(line);
        }
        return sb.toString().trim();
    }

    private static Metadata extractMetadata(String rawText) {
        String program = null;
        String subject = null;
        String gradeYear = null;

        Matcher m = PROGRAM_LINE.matcher(rawText);
        if (m.find()) {
            program = m.group(1); // e.g. "IB MYP"
            String subjectPart = m.group(2); // e.g. "Python Software Design"
            if (subjectPart != null && !subjectPart.isBlank()) {
                subject = subjectPart.trim();
            }
            String gradePart = m.group(3); // e.g. "Year 5"
            if (gradePart != null && !gradePart.isBlank()) {
                gradeYear = gradePart.trim();
            }
        }
        return new Metadata(
                program,
                subject,
                gradeYear
        );
    }

    public record AssignmentPdfParsingResult(
            UnitPlanStructuredContent structuredContent,
            String program,
            String subject,
            String gradeYear
    ) {
    }

    private record Metadata(
            String program,
            String subject,
            String gradeYear
    ) {
    }
}

