package com.newton.teacher_helper.adaptation.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

public final class PdfFontLoader {
    private static final Logger log = LoggerFactory.getLogger(PdfFontLoader.class);

    private PdfFontLoader() {
    }

    public static PdfFontSet load(PDDocument document) throws java.io.IOException {
        PDFont regular = loadVariant(document, FontVariant.REGULAR);
        PDFont bold = loadVariant(document, FontVariant.BOLD);
        PDFont italic = loadVariant(document, FontVariant.ITALIC);
        PDFont boldItalic = loadVariant(document, FontVariant.BOLD_ITALIC);

        if (!PdfTextUtil.supportsGeorgian(bold)) {
            bold = regular;
        }
        if (!PdfTextUtil.supportsGeorgian(italic)) {
            italic = regular;
        }
        if (!PdfTextUtil.supportsGeorgian(boldItalic)) {
            boldItalic = PdfTextUtil.supportsGeorgian(bold) ? bold : regular;
        }

        return new PdfFontSet(regular, bold, italic, boldItalic);
    }

    private enum FontVariant {
        REGULAR,
        BOLD,
        ITALIC,
        BOLD_ITALIC
    }

    private static PDFont loadVariant(PDDocument document, FontVariant variant) throws java.io.IOException {
        for (String resourcePath : classpathCandidates(variant)) {
            PDFont candidate = loadClasspathFont(document, resourcePath);
            if (candidate != null && PdfTextUtil.supportsGeorgian(candidate)) {
                return candidate;
            }
        }

        for (String systemPath : systemCandidates()) {
            PDFont candidate = loadSystemFont(document, systemPath);
            if (candidate != null && PdfTextUtil.supportsGeorgian(candidate)) {
                return candidate;
            }
        }

        log.warn("No Georgian-capable font found for {}; using built-in Helvetica", variant);
        return helveticaFallback(variant);
    }

    private static PDFont loadClasspathFont(PDDocument document, String resourcePath) {
        try (InputStream in = PdfFontLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            return PDType0Font.load(document, in, true);
        } catch (Exception ex) {
            log.warn("Failed to load classpath font {}", resourcePath, ex);
            return null;
        }
    }

    private static PDFont loadSystemFont(PDDocument document, String systemPath) {
        Path path = Path.of(systemPath);
        if (!Files.exists(path)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(path)) {
            return PDType0Font.load(document, in, true);
        } catch (Exception ex) {
            log.warn("Failed to load system font {}", systemPath, ex);
            return null;
        }
    }

    private static String[] systemCandidates() {
        return new String[]{
                "C:/Windows/Fonts/sylfaen.ttf",
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/System/Library/Fonts/Supplemental/Arial Unicode.ttf",
                "C:/Windows/Fonts/arial.ttf"
        };
    }

    private static PDFont helveticaFallback(FontVariant variant) {
        return switch (variant) {
            case REGULAR -> new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            case BOLD -> new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            case ITALIC -> new PDType1Font(Standard14Fonts.FontName.HELVETICA_OBLIQUE);
            case BOLD_ITALIC -> new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD_OBLIQUE);
        };
    }

    private static String[] classpathCandidates(FontVariant variant) {
        return switch (variant) {
            case REGULAR -> new String[]{
                    "/fonts/NotoSansGeorgian-Regular.ttf",
                    "/fonts/NotoSerifGeorgian-Regular.ttf",
                    "/fonts/NotoSans-Regular.ttf"
            };
            case BOLD -> new String[]{
                    "/fonts/NotoSansGeorgian-Bold.ttf",
                    "/fonts/NotoSerifGeorgian-Bold.ttf",
                    "/fonts/NotoSans-Bold.ttf",
                    "/fonts/NotoSans-Regular.ttf"
            };
            case ITALIC -> new String[]{
                    "/fonts/NotoSansGeorgian-Regular.ttf",
                    "/fonts/NotoSans-Italic.ttf",
                    "/fonts/NotoSans-Regular.ttf"
            };
            case BOLD_ITALIC -> new String[]{
                    "/fonts/NotoSansGeorgian-Bold.ttf",
                    "/fonts/NotoSans-BoldItalic.ttf",
                    "/fonts/NotoSans-Bold.ttf",
                    "/fonts/NotoSans-Regular.ttf"
            };
        };
    }
}
