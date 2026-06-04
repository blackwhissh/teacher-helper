package com.newton.teacher_helper.adaptation.pdf;

import org.apache.pdfbox.pdmodel.font.PDFont;

public final class PdfTextUtil {
    /** Sample string used to detect Georgian-capable fonts (letters from the Georgian test fixture). */
    static final String GEORGIAN_SAMPLE = "მარიამი";

    private PdfTextUtil() {
    }

    public static boolean supportsGeorgian(PDFont font) {
        if (font == null) {
            return false;
        }
        return GEORGIAN_SAMPLE.codePoints().allMatch(cp -> canRender(font, cp));
    }

    public static boolean canRender(PDFont font, int codePoint) {
        try {
            font.encode(Character.toString(codePoint));
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    public static String sanitizeForFont(String text, PDFont font) {
        if (text == null || text.isBlank()) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            if (cp == '\n' || cp == '\r' || cp == '\t') {
                sb.appendCodePoint(cp);
            } else if (canRender(font, cp)) {
                sb.appendCodePoint(cp);
            } else {
                sb.append('?');
            }
        });
        return sb.toString();
    }

    public static float measure(String text, PDFont font, float fontSize) throws java.io.IOException {
        if (text == null || text.isEmpty()) {
            return 0f;
        }
        String sanitized = sanitizeForFont(text, font);
        return font.getStringWidth(sanitized) / 1000f * fontSize;
    }
}
