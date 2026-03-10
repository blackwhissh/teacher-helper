package com.newton.teacher_helper.adaptation;

import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedActivity;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedAssessment;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedUnitPlanResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptResponse;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

@Service
public class AdaptationPdfService {
    private static final Logger log = LoggerFactory.getLogger(AdaptationPdfService.class);

    private static final float MARGIN = 50f;
    private static final float TITLE_SIZE = 16f;
    private static final float HEADER_SIZE = 12f;
    private static final float BODY_SIZE = 10f;
    private static final float LINE_HEIGHT = 14f;

    public byte[] generatePdf(AdaptedUnitPlanResponse adaptation) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDFont titleFont = loadFont(document, true);
            PDFont headerFont = titleFont;
            PDFont bodyFont = loadFont(document, false);

            List<RenderLine> lines = toRenderLines(adaptation, titleFont, headerFont, bodyFont);

            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);

            float y = page.getMediaBox().getHeight() - MARGIN;
            float maxWidth = page.getMediaBox().getWidth() - (MARGIN * 2);

            PDPageContentStream stream = new PDPageContentStream(document, page);
            for (RenderLine line : lines) {
                if (y < MARGIN + LINE_HEIGHT) {
                    stream.close();
                    page = new PDPage(PDRectangle.LETTER);
                    document.addPage(page);
                    stream = new PDPageContentStream(document, page);
                    y = page.getMediaBox().getHeight() - MARGIN;
                    maxWidth = page.getMediaBox().getWidth() - (MARGIN * 2);
                }

                List<String> wrapped = wrap(line.text(), line.font(), line.fontSize(), maxWidth);
                for (String wrappedLine : wrapped) {
                    if (y < MARGIN + LINE_HEIGHT) {
                        stream.close();
                        page = new PDPage(PDRectangle.LETTER);
                        document.addPage(page);
                        stream = new PDPageContentStream(document, page);
                        y = page.getMediaBox().getHeight() - MARGIN;
                    }
                    stream.beginText();
                    stream.setFont(line.font(), line.fontSize());
                    stream.newLineAtOffset(MARGIN, y);
                    stream.showText(wrappedLine);
                    stream.endText();
                    y -= LINE_HEIGHT;
                }
            }

            stream.close();
            document.save(out);
            return out.toByteArray();
        }
    }

    public byte[] generateCustomPromptPdf(CustomPromptResponse customPrompt) throws IOException {
        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDFont titleFont = loadFont(document, true);
            PDFont headerFont = titleFont;
            PDFont bodyFont = loadFont(document, false);

            List<RenderLine> lines = toRenderLines(customPrompt, titleFont, headerFont, bodyFont);

            PDPage page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);

            float y = page.getMediaBox().getHeight() - MARGIN;
            float maxWidth = page.getMediaBox().getWidth() - (MARGIN * 2);

            PDPageContentStream stream = new PDPageContentStream(document, page);
            for (RenderLine line : lines) {
                if (y < MARGIN + LINE_HEIGHT) {
                    stream.close();
                    page = new PDPage(PDRectangle.LETTER);
                    document.addPage(page);
                    stream = new PDPageContentStream(document, page);
                    y = page.getMediaBox().getHeight() - MARGIN;
                    maxWidth = page.getMediaBox().getWidth() - (MARGIN * 2);
                }

                List<String> wrapped = wrap(line.text(), line.font(), line.fontSize(), maxWidth);
                for (String wrappedLine : wrapped) {
                    if (y < MARGIN + LINE_HEIGHT) {
                        stream.close();
                        page = new PDPage(PDRectangle.LETTER);
                        document.addPage(page);
                        stream = new PDPageContentStream(document, page);
                        y = page.getMediaBox().getHeight() - MARGIN;
                    }
                    stream.beginText();
                    stream.setFont(line.font(), line.fontSize());
                    stream.newLineAtOffset(MARGIN, y);
                    stream.showText(wrappedLine);
                    stream.endText();
                    y -= LINE_HEIGHT;
                }
            }

            stream.close();
            document.save(out);
            return out.toByteArray();
        }
    }

    private List<RenderLine> toRenderLines(AdaptedUnitPlanResponse adaptation, PDFont titleFont, PDFont headerFont, PDFont bodyFont) {
        List<RenderLine> lines = new ArrayList<>();

        lines.add(new RenderLine("Generated Unit Adaptation", titleFont, TITLE_SIZE));
        lines.add(blank(bodyFont));
        lines.add(body("Student: " + valueOrDash(adaptation.studentName()), bodyFont));
        lines.add(body("Language: " + valueOrDash(adaptation.preferredLanguage()), bodyFont));
        lines.add(body("Created: " + valueOrDash(adaptation.createdAt() != null ? adaptation.createdAt().toString() : null), bodyFont));
        lines.add(blank(bodyFont));

        lines.add(header("Adaptation Summary", headerFont));
        lines.add(body(valueOrDash(adaptation.adaptationSummary()), bodyFont));
        lines.add(blank(bodyFont));

        lines.add(header("Adapted Overview", headerFont));
        lines.add(body(valueOrDash(adaptation.adaptedOverview()), bodyFont));
        lines.add(blank(bodyFont));

        lines.add(header("Adapted Activities", headerFont));
        if (adaptation.adaptedActivities() == null || adaptation.adaptedActivities().isEmpty()) {
            lines.add(body("No adapted activities.", bodyFont));
        } else {
            for (AdaptedActivity activity : adaptation.adaptedActivities()) {
                lines.add(body("Original: " + valueOrDash(activity.originalActivitySummary()), bodyFont));
                lines.add(body("Adapted: " + valueOrDash(activity.adaptedDescription()), bodyFont));
                if (activity.supports() == null || activity.supports().isEmpty()) {
                    lines.add(body("Supports: -", bodyFont));
                } else {
                    lines.add(body("Supports:", bodyFont));
                    for (String support : activity.supports()) {
                        lines.add(body("- " + valueOrDash(support), bodyFont));
                    }
                }
                lines.add(blank(bodyFont));
            }
        }

        lines.add(header("Adapted Assessments", headerFont));
        if (adaptation.adaptedAssessments() == null || adaptation.adaptedAssessments().isEmpty()) {
            lines.add(body("No adapted assessments.", bodyFont));
        } else {
            for (AdaptedAssessment assessment : adaptation.adaptedAssessments()) {
                lines.add(body("Original: " + valueOrDash(assessment.originalAssessmentSummary()), bodyFont));
                lines.add(body("Adapted: " + valueOrDash(assessment.adaptedTaskDescription()), bodyFont));
                if (assessment.formatChanges() == null || assessment.formatChanges().isEmpty()) {
                    lines.add(body("Format changes: -", bodyFont));
                } else {
                    lines.add(body("Format changes:", bodyFont));
                    for (String change : assessment.formatChanges()) {
                        lines.add(body("- " + valueOrDash(change), bodyFont));
                    }
                }
                lines.add(blank(bodyFont));
            }
        }

        lines.add(header("General Recommendations", headerFont));
        if (adaptation.generalRecommendations() == null || adaptation.generalRecommendations().isEmpty()) {
            lines.add(body("No recommendations.", bodyFont));
        } else {
            for (String recommendation : adaptation.generalRecommendations()) {
                lines.add(body("- " + valueOrDash(recommendation), bodyFont));
            }
        }

        return lines;
    }

    private List<RenderLine> toRenderLines(CustomPromptResponse customPrompt, PDFont titleFont, PDFont headerFont, PDFont bodyFont) {
        List<RenderLine> lines = new ArrayList<>();

        lines.add(new RenderLine("Custom Prompt Output", titleFont, TITLE_SIZE));
        lines.add(blank(bodyFont));
        lines.add(body("Student: " + valueOrDash(customPrompt.studentName()), bodyFont));
        lines.add(body("Language: " + valueOrDash(customPrompt.preferredLanguage()), bodyFont));
        lines.add(blank(bodyFont));
        lines.add(header("Prompt", headerFont));
        lines.add(body(valueOrDash(customPrompt.taskPrompt()), bodyFont));
        lines.add(blank(bodyFont));
        lines.add(header("Generated Content", headerFont));
        lines.add(body(valueOrDash(customPrompt.generatedContent()), bodyFont));

        return lines;
    }

    private static RenderLine header(String text, PDFont headerFont) {
        return new RenderLine(text, headerFont, HEADER_SIZE);
    }

    private static RenderLine body(String text, PDFont bodyFont) {
        return new RenderLine(text, bodyFont, BODY_SIZE);
    }

    private static RenderLine blank(PDFont bodyFont) {
        return new RenderLine(" ", bodyFont, BODY_SIZE);
    }

    private static List<String> wrap(String text, PDFont font, float fontSize, float maxWidth) throws IOException {
        String sanitized = sanitizeForFont(text, font);
        if (sanitized == null || sanitized.isBlank()) {
            return List.of("-");
        }
        List<String> wrapped = new ArrayList<>();

        String normalized = sanitized.replace("\r\n", "\n").replace('\r', '\n');
        String[] logicalLines = normalized.split("\n", -1);
        for (String logicalLine : logicalLines) {
            if (logicalLine.isBlank()) {
                wrapped.add(" ");
                continue;
            }
            String[] words = logicalLine.split("\\s+");
            StringBuilder current = new StringBuilder();

            for (String word : words) {
                String candidate = current.isEmpty() ? word : current + " " + word;
                float width = font.getStringWidth(candidate) / 1000f * fontSize;
                if (width <= maxWidth) {
                    current.setLength(0);
                    current.append(candidate);
                } else {
                    if (!current.isEmpty()) {
                        wrapped.add(current.toString());
                    }
                    current.setLength(0);
                    current.append(word);
                }
            }

            if (!current.isEmpty()) {
                wrapped.add(current.toString());
            }
        }

        return wrapped.isEmpty() ? List.of("-") : wrapped;
    }

    /**
     * Remove or replace characters that cannot be represented by the given font.
     * With a Unicode font like Noto Sans this should keep Georgian characters,
     * and only degrade truly unsupported glyphs (for example, some emojis).
     */
    private static String sanitizeForFont(String text, PDFont font) throws IOException {
        if (text == null || text.isBlank()) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            String ch = text.substring(i, i + 1);
            if ("\n".equals(ch) || "\r".equals(ch) || "\t".equals(ch)) {
                sb.append(ch);
                continue;
            }
            try {
                font.encode(ch);
                sb.append(ch);
            } catch (Exception ex) {
                sb.append('?');
            }
        }
        return sb.toString();
    }

    private static String valueOrDash(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value;
    }

    private static PDFont loadFont(PDDocument document, boolean bold) throws IOException {
        PDFont firstLoaded = null;

        String[] classpathCandidates = bold
                ? new String[]{
                "/fonts/NotoSansGeorgian-Bold.ttf",
                "/fonts/NotoSerifGeorgian-Bold.ttf",
                "/fonts/NotoSans-Bold.ttf",
                "/fonts/NotoSans-Regular.ttf"
        }
                : new String[]{
                "/fonts/NotoSansGeorgian-Regular.ttf",
                "/fonts/NotoSerifGeorgian-Regular.ttf",
                "/fonts/NotoSans-Regular.ttf"
        };

        for (String resourcePath : classpathCandidates) {
            try (InputStream in = AdaptationPdfService.class.getResourceAsStream(resourcePath)) {
                if (in == null) {
                    continue;
                }
                PDFont candidate = PDType0Font.load(document, in, true);
                if (firstLoaded == null) {
                    firstLoaded = candidate;
                }
                if (supportsGeorgian(candidate)) {
                    return candidate;
                }
            } catch (Exception ex) {
                log.warn("Failed to load classpath font {}", resourcePath, ex);
            }
        }

        String[] systemCandidates = new String[]{
                "C:/Windows/Fonts/sylfaen.ttf",
                "C:/Windows/Fonts/arial.ttf"
        };
        for (String systemPath : systemCandidates) {
            Path path = Path.of(systemPath);
            if (!Files.exists(path)) {
                continue;
            }
            try (InputStream in = Files.newInputStream(path)) {
                PDFont candidate = PDType0Font.load(document, in, true);
                if (firstLoaded == null) {
                    firstLoaded = candidate;
                }
                if (supportsGeorgian(candidate)) {
                    return candidate;
                }
            } catch (Exception ex) {
                log.warn("Failed to load system font {}", systemPath, ex);
            }
        }

        if (firstLoaded != null) {
            log.warn("No Georgian-capable font found; using first loaded fallback font");
            return firstLoaded;
        }

        // Last-resort fallback to standard Helvetica.
        return new PDType1Font(bold ? Standard14Fonts.FontName.HELVETICA_BOLD : Standard14Fonts.FontName.HELVETICA);
    }

    private static boolean supportsGeorgian(PDFont font) {
        try {
            font.encode("ა");
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    private record RenderLine(String text, PDFont font, float fontSize) {
    }
}
