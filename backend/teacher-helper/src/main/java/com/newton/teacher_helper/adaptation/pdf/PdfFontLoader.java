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
        return new PdfFontSet(
                loadVariant(document, FontVariant.REGULAR),
                loadVariant(document, FontVariant.BOLD),
                loadVariant(document, FontVariant.ITALIC),
                loadVariant(document, FontVariant.BOLD_ITALIC)
        );
    }

    private enum FontVariant {
        REGULAR,
        BOLD,
        ITALIC,
        BOLD_ITALIC
    }

    private static PDFont loadVariant(PDDocument document, FontVariant variant) throws java.io.IOException {
        PDFont firstLoaded = null;

        for (String resourcePath : classpathCandidates(variant)) {
            try (InputStream in = PdfFontLoader.class.getResourceAsStream(resourcePath)) {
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

        for (String systemPath : new String[]{"C:/Windows/Fonts/sylfaen.ttf", "C:/Windows/Fonts/arial.ttf"}) {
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
            log.warn("No Georgian-capable font found for {}; using first loaded fallback", variant);
            return firstLoaded;
        }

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

    private static boolean supportsGeorgian(PDFont font) {
        try {
            font.encode("ა");
            return true;
        } catch (Exception ex) {
            return false;
        }
    }
}
