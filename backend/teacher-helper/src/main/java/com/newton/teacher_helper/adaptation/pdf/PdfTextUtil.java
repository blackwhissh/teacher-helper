package com.newton.teacher_helper.adaptation.pdf;

import org.apache.pdfbox.pdmodel.font.PDFont;

public final class PdfTextUtil {
    private PdfTextUtil() {
    }

    public static String sanitizeForFont(String text, PDFont font) {
        if (text == null || text.isBlank()) {
            return text;
        }
        try {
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
        } catch (Exception ex) {
            return text;
        }
    }

    public static float measure(String text, PDFont font, float fontSize) throws java.io.IOException {
        if (text == null || text.isEmpty()) {
            return 0f;
        }
        return font.getStringWidth(text) / 1000f * fontSize;
    }
}
