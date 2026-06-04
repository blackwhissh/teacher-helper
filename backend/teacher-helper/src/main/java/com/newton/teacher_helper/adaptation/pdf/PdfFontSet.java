package com.newton.teacher_helper.adaptation.pdf;

import org.apache.pdfbox.pdmodel.font.PDFont;

public record PdfFontSet(PDFont regular, PDFont bold, PDFont italic, PDFont boldItalic) {

    public PDFont resolve(boolean wantBold, boolean wantItalic) {
        if (wantBold && wantItalic) {
            return boldItalic;
        }
        if (wantBold) {
            return bold;
        }
        if (wantItalic) {
            return italic;
        }
        return regular;
    }
}
