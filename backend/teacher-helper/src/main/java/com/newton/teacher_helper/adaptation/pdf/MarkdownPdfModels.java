package com.newton.teacher_helper.adaptation.pdf;

import java.util.List;

public final class MarkdownPdfModels {
    private MarkdownPdfModels() {
    }

    public record TextRun(String text, boolean bold, boolean italic) {
    }

    public enum ParagraphKind {
        BODY,
        MINI_HEADING
    }

    public sealed interface Block permits HeadingBlock, ParagraphBlock, ListItemBlock, TableBlock, SpacerBlock {
    }

    public record HeadingBlock(int level, List<TextRun> runs) implements Block {
    }

    public record ParagraphBlock(ParagraphKind kind, List<TextRun> runs) implements Block {
    }

    public record ListItemBlock(boolean ordered, int orderNumber, int depth, List<TextRun> runs) implements Block {
    }

    public record TableBlock(List<List<List<TextRun>>> rows) implements Block {
    }

    public record SpacerBlock(float gapPt) implements Block {
    }
}
