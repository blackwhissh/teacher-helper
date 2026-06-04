package com.newton.teacher_helper.adaptation.pdf;

import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.Block;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.HeadingBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.ListItemBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.ParagraphBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.ParagraphKind;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.SpacerBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.TableBlock;
import com.newton.teacher_helper.adaptation.pdf.MarkdownPdfModels.TextRun;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TableBody;
import org.commonmark.ext.gfm.tables.TableCell;
import org.commonmark.ext.gfm.tables.TableHead;
import org.commonmark.ext.gfm.tables.TableRow;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.BulletList;
import org.commonmark.node.Emphasis;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.ListItem;
import org.commonmark.node.Node;
import org.commonmark.node.OrderedList;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.StrongEmphasis;
import org.commonmark.node.Text;
import org.commonmark.node.ThematicBreak;
import org.commonmark.parser.Parser;

import java.util.ArrayList;
import java.util.List;

public final class MarkdownDocumentParser {
    private static final Parser PARSER = Parser.builder()
            .extensions(List.<Extension>of(TablesExtension.create()))
            .build();

    private MarkdownDocumentParser() {
    }

    public static List<Block> parse(String markdown) {
        if (markdown == null || markdown.isBlank()) {
            return List.of(new ParagraphBlock(ParagraphKind.BODY, List.of(new TextRun("-", false, false))));
        }
        Node document = PARSER.parse(markdown);
        List<Block> blocks = new ArrayList<>();
        for (Node node = document.getFirstChild(); node != null; node = node.getNext()) {
            blocks.addAll(parseTopLevel(node));
        }
        return blocks.isEmpty()
                ? List.of(new ParagraphBlock(ParagraphKind.BODY, List.of(new TextRun("-", false, false))))
                : List.copyOf(blocks);
    }

    private static List<Block> parseTopLevel(Node node) {
        if (node instanceof Heading heading) {
            return List.of(new HeadingBlock(heading.getLevel(), inlineRuns(heading)));
        }
        if (node instanceof Paragraph paragraph) {
            List<TextRun> runs = inlineRuns(paragraph);
            ParagraphKind kind = isMiniHeading(paragraph, runs) ? ParagraphKind.MINI_HEADING : ParagraphKind.BODY;
            return List.of(new ParagraphBlock(kind, runs));
        }
        if (node instanceof BulletList bulletList) {
            return parseList(bulletList, false, 1);
        }
        if (node instanceof OrderedList orderedList) {
            return parseList(orderedList, true, orderedList.getStartNumber());
        }
        if (node instanceof org.commonmark.ext.gfm.tables.TableBlock tableBlock) {
            return parseTable(tableBlock);
        }
        if (node instanceof ThematicBreak) {
            return List.of(new SpacerBlock(8f));
        }
        return List.of();
    }

    private static List<Block> parseList(Node listNode, boolean ordered, int startNumber) {
        List<Block> blocks = new ArrayList<>();
        int counter = startNumber;
        for (Node item = listNode.getFirstChild(); item != null; item = item.getNext()) {
            if (!(item instanceof ListItem listItem)) {
                continue;
            }
            int depth = listDepth(listItem);
            for (Node child = listItem.getFirstChild(); child != null; child = child.getNext()) {
                if (child instanceof Paragraph paragraph) {
                    blocks.add(new ListItemBlock(ordered, ordered ? counter++ : 0, depth, inlineRuns(paragraph)));
                } else if (child instanceof BulletList nestedBullet) {
                    blocks.addAll(parseList(nestedBullet, false, 1));
                } else if (child instanceof OrderedList nestedOrdered) {
                    blocks.addAll(parseList(nestedOrdered, true, nestedOrdered.getStartNumber()));
                }
            }
        }
        return blocks;
    }

    private static List<Block> parseTable(org.commonmark.ext.gfm.tables.TableBlock tableBlock) {
        List<List<List<TextRun>>> rows = new ArrayList<>();
        for (Node section = tableBlock.getFirstChild(); section != null; section = section.getNext()) {
            if (section instanceof TableHead tableHead) {
                appendTableRows(rows, tableHead);
            } else if (section instanceof TableBody tableBody) {
                appendTableRows(rows, tableBody);
            }
        }
        return rows.isEmpty() ? List.of() : List.of(new TableBlock(rows));
    }

    private static void appendTableRows(List<List<List<TextRun>>> rows, Node section) {
        for (Node rowNode = section.getFirstChild(); rowNode != null; rowNode = rowNode.getNext()) {
            if (!(rowNode instanceof TableRow tableRow)) {
                continue;
            }
            List<List<TextRun>> cells = new ArrayList<>();
            for (Node cellNode = tableRow.getFirstChild(); cellNode != null; cellNode = cellNode.getNext()) {
                if (cellNode instanceof TableCell tableCell) {
                    cells.add(inlineRuns(tableCell));
                }
            }
            if (!cells.isEmpty()) {
                rows.add(cells);
            }
        }
    }

    private static int listDepth(ListItem listItem) {
        int depth = 0;
        Node parent = listItem.getParent();
        while (parent != null) {
            if (parent instanceof BulletList || parent instanceof OrderedList) {
                depth++;
            }
            parent = parent.getParent();
        }
        return Math.max(0, depth - 1);
    }

    private static boolean isMiniHeading(Paragraph paragraph, List<TextRun> runs) {
        if (runs.size() != 1 || !runs.getFirst().bold() || runs.getFirst().italic()) {
            return false;
        }
        Node child = paragraph.getFirstChild();
        return child instanceof StrongEmphasis && child.getNext() == null;
    }

    private static List<TextRun> inlineRuns(Node container) {
        InlineCollector collector = new InlineCollector();
        for (Node child = container.getFirstChild(); child != null; child = child.getNext()) {
            collector.collect(child, false, false);
        }
        return collector.finish();
    }

    private static final class InlineCollector {
        private final List<TextRun> runs = new ArrayList<>();
        private final StringBuilder current = new StringBuilder();
        private boolean bold;
        private boolean italic;

        void collect(Node node, boolean bold, boolean italic) {
            if (node instanceof Text text) {
                append(text.getLiteral(), bold, italic);
            } else if (node instanceof StrongEmphasis strong) {
                visitChildren(strong, true, italic);
            } else if (node instanceof Emphasis emphasis) {
                visitChildren(emphasis, bold, true);
            } else if (node instanceof SoftLineBreak || node instanceof HardLineBreak) {
                append(" ", bold, italic);
            } else {
                visitChildren(node, bold, italic);
            }
        }

        private void visitChildren(Node node, boolean bold, boolean italic) {
            for (Node child = node.getFirstChild(); child != null; child = child.getNext()) {
                collect(child, bold, italic);
            }
        }

        private void append(String text, boolean bold, boolean italic) {
            if (text == null || text.isEmpty()) {
                return;
            }
            if (!current.isEmpty() && this.bold == bold && this.italic == italic) {
                current.append(text);
                return;
            }
            flush();
            this.bold = bold;
            this.italic = italic;
            current.append(text);
        }

        List<TextRun> finish() {
            flush();
            if (runs.isEmpty()) {
                runs.add(new TextRun(" ", false, false));
            }
            return List.copyOf(runs);
        }

        private void flush() {
            if (current.isEmpty()) {
                return;
            }
            runs.add(new TextRun(current.toString(), bold, italic));
            current.setLength(0);
        }
    }
}
