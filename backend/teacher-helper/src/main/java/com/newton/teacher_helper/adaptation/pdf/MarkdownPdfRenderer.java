package com.newton.teacher_helper.adaptation.pdf;

import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.Block;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.HeadingBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.ListItemBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.ParagraphBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.ParagraphKind;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.SpacerBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.TableBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.TextRun;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class MarkdownPdfRenderer {
    private static final float MARGIN = 50f;
    private static final float BODY_SIZE = 10f;
    private static final float MINI_HEADING_SIZE = 12f;
    private static final float TABLE_SIZE = 9f;
    private static final float LINE_GAP = 2f;
    private static final float PARAGRAPH_GAP = 6f;
    private static final float LIST_INDENT = 18f;

    private MarkdownPdfRenderer() {
    }

    public static void render(
            PDDocument document,
            PageLayout layout,
            PdfFontSet fonts,
            String markdown
    ) throws IOException {
        List<Block> blocks = MarkdownDocumentParser.parse(markdown);
        for (Block block : blocks) {
            if (block instanceof HeadingBlock heading) {
                renderRuns(
                        document,
                        layout,
                        fonts,
                        heading.runs(),
                        headingSize(heading.level()),
                        true,
                        false,
                        PARAGRAPH_GAP
                );
            } else if (block instanceof ParagraphBlock paragraph) {
                if (paragraph.kind() == ParagraphKind.MINI_HEADING) {
                    renderRuns(
                            document,
                            layout,
                            fonts,
                            paragraph.runs(),
                            MINI_HEADING_SIZE,
                            true,
                            false,
                            PARAGRAPH_GAP
                    );
                } else {
                    renderRuns(
                            document,
                            layout,
                            fonts,
                            paragraph.runs(),
                            BODY_SIZE,
                            false,
                            false,
                            PARAGRAPH_GAP
                    );
                }
            } else if (block instanceof ListItemBlock item) {
                String prefix = item.ordered() ? item.orderNumber() + ". " : "• ";
                List<TextRun> prefixed = new ArrayList<>();
                prefixed.add(new TextRun(prefix, false, false));
                prefixed.addAll(item.runs());
                float indent = LIST_INDENT * (item.depth() + 1);
                renderRunsWithIndent(
                        document,
                        layout,
                        fonts,
                        prefixed,
                        BODY_SIZE,
                        indent,
                        PARAGRAPH_GAP / 2f
                );
            } else if (block instanceof TableBlock table) {
                renderTable(document, layout, fonts, table);
            } else if (block instanceof SpacerBlock spacer) {
                layout.advance(spacer.gapPt());
            }
        }
    }

    public static PageLayout newLayout(PDDocument document) throws IOException {
        PDPage page = new PDPage(PDRectangle.LETTER);
        document.addPage(page);
        PDPageContentStream stream = new PDPageContentStream(document, page);
        float y = page.getMediaBox().getHeight() - MARGIN;
        float maxWidth = page.getMediaBox().getWidth() - (MARGIN * 2);
        return new PageLayout(document, page, stream, y, maxWidth);
    }

    public static void writePlainLine(
            PDDocument document,
            PageLayout layout,
            PdfFontSet fonts,
            String text,
            float fontSize,
            boolean bold,
            float gapAfter
    ) throws IOException {
        String sanitized = PdfTextUtil.sanitizeForFont(text == null || text.isBlank() ? "-" : text, fonts.regular());
        renderRuns(
                document,
                layout,
                fonts,
                List.of(new TextRun(sanitized, bold, false)),
                fontSize,
                bold,
                false,
                gapAfter
        );
    }

    private static float headingSize(int level) {
        return switch (level) {
            case 1 -> 16f;
            case 2 -> 13f;
            default -> 12f;
        };
    }

    private static void renderRuns(
            PDDocument document,
            PageLayout layout,
            PdfFontSet fonts,
            List<TextRun> runs,
            float fontSize,
            boolean forceBold,
            boolean forceItalic,
            float gapAfter
    ) throws IOException {
        renderRunsWithIndent(document, layout, fonts, runs, fontSize, 0f, gapAfter, forceBold, forceItalic);
    }

    private static void renderRunsWithIndent(
            PDDocument document,
            PageLayout layout,
            PdfFontSet fonts,
            List<TextRun> runs,
            float fontSize,
            float indent,
            float gapAfter
    ) throws IOException {
        renderRunsWithIndent(document, layout, fonts, runs, fontSize, indent, gapAfter, false, false);
    }

    private static void renderRunsWithIndent(
            PDDocument document,
            PageLayout layout,
            PdfFontSet fonts,
            List<TextRun> runs,
            float fontSize,
            float indent,
            float gapAfter,
            boolean forceBold,
            boolean forceItalic
    ) throws IOException {
        List<StyledWord> words = toWords(fonts, runs, fontSize, forceBold, forceItalic);
        if (words.isEmpty()) {
            layout.advance(fontSize + gapAfter);
            return;
        }

        float usableWidth = layout.maxWidth() - indent;
        List<List<StyledWord>> lines = wrapWords(words, usableWidth);
        for (List<StyledWord> line : lines) {
            layout.ensureSpace(fontSize + LINE_GAP);
            float x = MARGIN + indent;
            float y = layout.y();
            for (StyledWord word : line) {
                String text = PdfTextUtil.sanitizeForFont(word.text(), word.font());
                if (text.isEmpty()) {
                    continue;
                }
                layout.stream().beginText();
                layout.stream().setFont(word.font(), word.fontSize());
                layout.stream().newLineAtOffset(x, y);
                layout.stream().showText(text);
                layout.stream().endText();
                x += PdfTextUtil.measure(text, word.font(), word.fontSize());
                if (!word.text().endsWith(" ")) {
                    x += PdfTextUtil.measure(" ", word.font(), word.fontSize());
                }
            }
            layout.setY(y - (fontSize + LINE_GAP));
        }
        layout.advance(gapAfter);
    }

    private static void renderTable(
            PDDocument document,
            PageLayout layout,
            PdfFontSet fonts,
            TableBlock table
    ) throws IOException {
        List<List<List<TextRun>>> rows = table.rows();
        if (rows.isEmpty()) {
            return;
        }
        int columns = rows.stream().mapToInt(List::size).max().orElse(1);
        float cellWidth = layout.maxWidth() / columns;
        float cellPadding = 4f;
        float rowHeight = TABLE_SIZE + 8f;

        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            List<List<TextRun>> row = rows.get(rowIndex);
            layout.ensureSpace(rowHeight + 4f);
            float yTop = layout.y();
            float yBottom = yTop - rowHeight;

            for (int col = 0; col < columns; col++) {
                float x = MARGIN + col * cellWidth;
                layout.stream().setLineWidth(0.5f);
                layout.stream().addRect(x, yBottom, cellWidth, rowHeight);
                layout.stream().stroke();

                if (col < row.size()) {
                    boolean header = rowIndex == 0;
                    List<TextRun> cellRuns = row.get(col);
                    List<StyledWord> words = toWords(fonts, cellRuns, TABLE_SIZE, header, false);
                    drawCellText(layout, fonts, words, x + cellPadding, yTop - cellPadding - TABLE_SIZE, cellWidth - (cellPadding * 2), header);
                }
            }
            layout.setY(yBottom - PARAGRAPH_GAP);
        }
    }

    private static void drawCellText(
            PageLayout layout,
            PdfFontSet fonts,
            List<StyledWord> words,
            float startX,
            float startY,
            float maxWidth,
            boolean header
    ) throws IOException {
        List<List<StyledWord>> lines = wrapWords(words, maxWidth);
        float y = startY;
        int maxLines = 3;
        for (int i = 0; i < Math.min(lines.size(), maxLines); i++) {
            float x = startX;
            for (StyledWord word : lines.get(i)) {
                String text = PdfTextUtil.sanitizeForFont(word.text(), word.font());
                layout.stream().beginText();
                layout.stream().setFont(word.font(), word.fontSize());
                layout.stream().newLineAtOffset(x, y);
                layout.stream().showText(text);
                layout.stream().endText();
                x += PdfTextUtil.measure(text, word.font(), word.fontSize());
            }
            y -= TABLE_SIZE + 2f;
        }
    }

    private static List<StyledWord> toWords(
            PdfFontSet fonts,
            List<TextRun> runs,
            float fontSize,
            boolean forceBold,
            boolean forceItalic
    ) {
        List<StyledWord> words = new ArrayList<>();
        for (TextRun run : runs) {
            boolean bold = forceBold || run.bold();
            boolean italic = forceItalic || run.italic();
            PDFont font = fonts.resolve(bold, italic);
            String normalized = run.text().replace("\r\n", "\n").replace('\r', '\n');
            for (String segment : normalized.split("\\s+", -1)) {
                if (segment.isEmpty()) {
                    continue;
                }
                words.add(new StyledWord(segment + " ", font, fontSize, bold, italic));
            }
        }
        return words;
    }

    private static List<List<StyledWord>> wrapWords(List<StyledWord> words, float maxWidth) throws IOException {
        List<List<StyledWord>> lines = new ArrayList<>();
        List<StyledWord> current = new ArrayList<>();
        float width = 0f;

        for (StyledWord word : words) {
            float wordWidth = PdfTextUtil.measure(word.text(), word.font(), word.fontSize());
            if (!current.isEmpty() && width + wordWidth > maxWidth) {
                lines.add(current);
                current = new ArrayList<>();
                width = 0f;
            }
            current.add(word);
            width += wordWidth;
        }
        if (!current.isEmpty()) {
            lines.add(current);
        }
        return lines.isEmpty() ? List.of(List.of()) : lines;
    }

    public static final class PageLayout {
        private final PDDocument document;
        private PDPage page;
        private PDPageContentStream stream;
        private float y;
        private final float maxWidth;

        PageLayout(PDDocument document, PDPage page, PDPageContentStream stream, float y, float maxWidth) {
            this.document = document;
            this.page = page;
            this.stream = stream;
            this.y = y;
            this.maxWidth = maxWidth;
        }

        public float y() {
            return y;
        }

        public void setY(float y) {
            this.y = y;
        }

        public float maxWidth() {
            return maxWidth;
        }

        public PDPageContentStream stream() {
            return stream;
        }

        public void advance(float amount) {
            y -= amount;
        }

        public void ensureSpace(float requiredHeight) throws IOException {
            if (y - requiredHeight >= MARGIN) {
                return;
            }
            stream.close();
            page = new PDPage(PDRectangle.LETTER);
            document.addPage(page);
            stream = new PDPageContentStream(document, page);
            y = page.getMediaBox().getHeight() - MARGIN;
        }

        public void close() throws IOException {
            stream.close();
        }
    }

    private record StyledWord(String text, PDFont font, float fontSize, boolean bold, boolean italic) {
    }
}
