package com.newton.teacher_helper.adaptation;

import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedActivity;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedAssessment;
import com.newton.teacher_helper.adaptation.AdaptationDtos.AdaptedUnitPlanResponse;
import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptResponse;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class AdaptationPdfService {

    private static final float MARGIN = 50f;
    private static final float TITLE_SIZE = 16f;
    private static final float HEADER_SIZE = 12f;
    private static final float BODY_SIZE = 10f;
    private static final float LINE_HEIGHT = 14f;

    private static final PDType1Font TITLE_FONT = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final PDType1Font HEADER_FONT = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final PDType1Font BODY_FONT = new PDType1Font(Standard14Fonts.FontName.HELVETICA);

    public byte[] generatePdf(AdaptedUnitPlanResponse adaptation) throws IOException {
        List<RenderLine> lines = toRenderLines(adaptation);

        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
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
        List<RenderLine> lines = toRenderLines(customPrompt);

        try (PDDocument document = new PDDocument();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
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

    private List<RenderLine> toRenderLines(AdaptedUnitPlanResponse adaptation) {
        List<RenderLine> lines = new ArrayList<>();

        lines.add(new RenderLine("Generated Unit Adaptation", TITLE_FONT, TITLE_SIZE));
        lines.add(blank());
        lines.add(body("Student: " + valueOrDash(adaptation.studentName())));
        lines.add(body("Language: " + valueOrDash(adaptation.preferredLanguage())));
        lines.add(body("Created: " + valueOrDash(adaptation.createdAt() != null ? adaptation.createdAt().toString() : null)));
        lines.add(blank());

        lines.add(header("Adaptation Summary"));
        lines.add(body(valueOrDash(adaptation.adaptationSummary())));
        lines.add(blank());

        lines.add(header("Adapted Overview"));
        lines.add(body(valueOrDash(adaptation.adaptedOverview())));
        lines.add(blank());

        lines.add(header("Adapted Activities"));
        if (adaptation.adaptedActivities() == null || adaptation.adaptedActivities().isEmpty()) {
            lines.add(body("No adapted activities."));
        } else {
            for (AdaptedActivity activity : adaptation.adaptedActivities()) {
                lines.add(body("Original: " + valueOrDash(activity.originalActivitySummary())));
                lines.add(body("Adapted: " + valueOrDash(activity.adaptedDescription())));
                if (activity.supports() == null || activity.supports().isEmpty()) {
                    lines.add(body("Supports: -"));
                } else {
                    lines.add(body("Supports:"));
                    for (String support : activity.supports()) {
                        lines.add(body("- " + valueOrDash(support)));
                    }
                }
                lines.add(blank());
            }
        }

        lines.add(header("Adapted Assessments"));
        if (adaptation.adaptedAssessments() == null || adaptation.adaptedAssessments().isEmpty()) {
            lines.add(body("No adapted assessments."));
        } else {
            for (AdaptedAssessment assessment : adaptation.adaptedAssessments()) {
                lines.add(body("Original: " + valueOrDash(assessment.originalAssessmentSummary())));
                lines.add(body("Adapted: " + valueOrDash(assessment.adaptedTaskDescription())));
                if (assessment.formatChanges() == null || assessment.formatChanges().isEmpty()) {
                    lines.add(body("Format changes: -"));
                } else {
                    lines.add(body("Format changes:"));
                    for (String change : assessment.formatChanges()) {
                        lines.add(body("- " + valueOrDash(change)));
                    }
                }
                lines.add(blank());
            }
        }

        lines.add(header("General Recommendations"));
        if (adaptation.generalRecommendations() == null || adaptation.generalRecommendations().isEmpty()) {
            lines.add(body("No recommendations."));
        } else {
            for (String recommendation : adaptation.generalRecommendations()) {
                lines.add(body("- " + valueOrDash(recommendation)));
            }
        }

        return lines;
    }

    private List<RenderLine> toRenderLines(CustomPromptResponse customPrompt) {
        List<RenderLine> lines = new ArrayList<>();

        lines.add(new RenderLine("Custom Prompt Output", TITLE_FONT, TITLE_SIZE));
        lines.add(blank());
        lines.add(body("Student: " + valueOrDash(customPrompt.studentName())));
        lines.add(body("Language: " + valueOrDash(customPrompt.preferredLanguage())));
        lines.add(blank());
        lines.add(header("Prompt"));
        lines.add(body(valueOrDash(customPrompt.taskPrompt())));
        lines.add(blank());
        lines.add(header("Generated Content"));
        lines.add(body(valueOrDash(customPrompt.generatedContent())));

        return lines;
    }

    private static RenderLine header(String text) {
        return new RenderLine(text, HEADER_FONT, HEADER_SIZE);
    }

    private static RenderLine body(String text) {
        return new RenderLine(text, BODY_FONT, BODY_SIZE);
    }

    private static RenderLine blank() {
        return new RenderLine(" ", BODY_FONT, BODY_SIZE);
    }

    private static List<String> wrap(String text, PDType1Font font, float fontSize, float maxWidth) throws IOException {
        if (text == null || text.isBlank()) {
            return List.of("-");
        }
        String[] words = text.replace("\r", " ").split("\\s+");
        List<String> wrapped = new ArrayList<>();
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
        return wrapped.isEmpty() ? List.of("-") : wrapped;
    }

    private static String valueOrDash(String value) {
        if (value == null || value.isBlank()) {
            return "-";
        }
        return value;
    }

    private record RenderLine(String text, PDType1Font font, float fontSize) {
    }
}
