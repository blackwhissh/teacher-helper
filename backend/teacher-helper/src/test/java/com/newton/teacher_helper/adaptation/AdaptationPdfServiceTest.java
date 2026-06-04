package com.newton.teacher_helper.adaptation;

import com.newton.teacher_helper.adaptation.AdaptationDtos.CustomPromptResponse;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdaptationPdfServiceTest {

    @Test
    void generateCustomPromptPdf_shouldRenderMarkdownStructure() throws Exception {
        AdaptationPdfService service = new AdaptationPdfService();
        String generated = """
                **Main idea**
                This paragraph explains a **key term** in plain language.

                1. First step with **action**
                2. Second step

                | Topic | Detail |
                | --- | --- |
                | Cell | Basic unit |
                """;
        CustomPromptResponse response = new CustomPromptResponse(
                2L,
                "Alex",
                "EN",
                "Adapt this text.",
                generated,
                null,
                null,
                "corr-md",
                "strict-v2",
                "gemini-2.5-flash",
                "analysis"
        );

        byte[] pdf = service.generateCustomPromptPdf(response);
        assertNotNull(pdf);
        assertTrue(pdf.length > 0);

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String extracted = new PDFTextStripper().getText(document);
            assertTrue(extracted.contains("Custom Prompt Output"));
            assertTrue(extracted.contains("Generated Content"));
            assertTrue(extracted.contains("Main idea"));
            assertTrue(extracted.contains("key term"));
            assertTrue(extracted.contains("First step"));
            assertTrue(extracted.contains("Cell"));
        }
    }

    @Test
    void generateCustomPromptPdf_shouldHandleGeorgianText() throws Exception {
        AdaptationPdfService service = new AdaptationPdfService();
        CustomPromptResponse response = new CustomPromptResponse(
                1L,
                "მარიამი",
                "KA",
                "გთხოვთ მოარგოთ ტექსტი დისლექსიის მქონე მოსწავლისთვის.\n\nაირჩიეთ სწორი პასუხი.",
                "ეს არის ადაპტირებული პასუხი ქართულ ენაზე.\n\n"
                        + "დაალაგეთ მოვლენები თანმიმდევრობით და შეავსეთ გამოტოვებული სიტყვები.",
                null,
                null,
                "corr-test",
                "strict-v2",
                "gemini-2.5-flash",
                "translation"
        );

        byte[] pdf = service.generateCustomPromptPdf(response);

        assertNotNull(pdf);
        assertTrue(pdf.length > 0);

        try (PDDocument document = Loader.loadPDF(pdf)) {
            String extracted = new PDFTextStripper().getText(document);
            // Stable assertions for all environments (including CI without Georgian fonts).
            assertTrue(extracted.contains("Custom Prompt Output"));
            assertTrue(extracted.contains("Student:"));

            // Stronger assertions when a Georgian-capable font is available.
            if (extracted.contains("მარიამი")) {
                assertTrue(extracted.contains("ეს არის ადაპტირებული პასუხი ქართულ ენაზე"));
            }
        }
    }
}
