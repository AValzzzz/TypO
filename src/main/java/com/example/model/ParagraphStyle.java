package com.example.model;

import com.example.model.settings.CodeTheme;

import javafx.scene.text.TextAlignment;

public record ParagraphStyle(CodeTheme codeTheme, TextAlignment alignment, ListKind list, int level, int start,
        double indent, double lineSpacing, double spaceBefore, double spaceAfter, int heading, String marker,
        double push) {

    public enum ListKind {
        BULLET, NUMBER
    }

    public static final int CONTINUE = -1;
    public static final int MAX_LEVEL = 8;
    public static final double LIST_STEP = 24;
    public static final double MARKER_WIDTH = 18;
    public static final double INDENT_STEP = 72 / 2.54;
    private static final double MAX_INDENT = 10 * INDENT_STEP;

    private static final int[] HEADING_SIZES = { 12, 24, 18, 14 };
    private static final double[] HEADING_BEFORE = { 0, 12, 10, 8 };
    private static final double[] HEADING_AFTER = { 0, 6, 4, 4 };

    public static final ParagraphStyle DEFAULT = new ParagraphStyle(null, TextAlignment.LEFT);

    public ParagraphStyle {
        if (alignment == null)
            alignment = TextAlignment.LEFT;
        level = Math.clamp(level, 0, MAX_LEVEL);
    }

    public ParagraphStyle(CodeTheme codeTheme, TextAlignment alignment) {
        this(codeTheme, alignment, null, 0, 0, 0, 1, 0, 0, 0, null, 0);
    }

    public static int headingSize(int heading) {
        return HEADING_SIZES[heading];
    }

    public boolean codeBlock() {
        return codeTheme != null;
    }

    public double textIndent() {
        return list != null ? LIST_STEP * (level + 1) : indent;
    }
    public boolean isRest() {
        return marker != null && marker.isEmpty();
    }

    public ParagraphStyle withAlignment(TextAlignment v) {
        return new ParagraphStyle(codeTheme, v, list, level, start, indent, lineSpacing, spaceBefore, spaceAfter,
                heading, marker, push);
    }

    public ParagraphStyle withCodeTheme(CodeTheme v) {
        return new ParagraphStyle(v, alignment, list, level, start, indent, lineSpacing, spaceBefore, spaceAfter,
                heading, marker, push);
    }

    public ParagraphStyle withList(ListKind kind, int newLevel, int newStart) {
        return new ParagraphStyle(codeTheme, alignment, kind, kind == null ? 0 : newLevel, kind == null ? 0 : newStart,
                kind == null ? indent : 0, lineSpacing, spaceBefore, spaceAfter, kind == null ? heading : 0, marker,
                push);
    }

    public ParagraphStyle withStart(int v) {
        return withList(list, level, v);
    }

    public ParagraphStyle withIndent(double v) {
        double points = v < 1 ? 0 : Math.min(v, MAX_INDENT);
        return new ParagraphStyle(codeTheme, alignment, list, level, start, points, lineSpacing,
                spaceBefore, spaceAfter, heading, marker, push);
    }

    public ParagraphStyle shifted(int steps) {
        return list != null ? withList(list, Math.clamp(level + steps, 0, MAX_LEVEL), 0)
                : withIndent(indent + steps * INDENT_STEP);
    }

    public ParagraphStyle withLineSpacing(double v) {
        return withSpacing(v, spaceBefore, spaceAfter);
    }

    public ParagraphStyle withSpaceAfter(double v) {
        return withSpacing(lineSpacing, spaceBefore, v);
    }

    public ParagraphStyle withSpacing(double lines, double before, double after) {
        return new ParagraphStyle(codeTheme, alignment, list, level, start, indent, lines, before, after, heading,
                marker, push);
    }

    public ParagraphStyle withHeading(int v) {
        return withHeading(v, HEADING_BEFORE[v], HEADING_AFTER[v]);
    }

    public ParagraphStyle withHeading(int v, double before, double after) {
        return new ParagraphStyle(codeTheme, alignment, v > 0 ? null : list, v > 0 ? 0 : level, v > 0 ? 0 : start,
                v > 0 ? 0 : indent, lineSpacing, before, after, v, marker, push);
    }

    public ParagraphStyle withMarker(String v) {
        return new ParagraphStyle(codeTheme, alignment, list, level, start, indent, lineSpacing, spaceBefore,
                spaceAfter, heading, v, push);
    }

    public ParagraphStyle withPush(double v) {
        return new ParagraphStyle(codeTheme, alignment, list, level, start, indent, lineSpacing, spaceBefore,
                spaceAfter, heading, marker, v);
    }

    public ParagraphStyle chosen() {
        return codeTheme == null && marker == null && push == 0 ? this
                : withCodeTheme(null).withMarker(null).withPush(0);
    }

    public static ParagraphStyle orDefault(ParagraphStyle s) {
        return s != null ? s : DEFAULT;
    }
}
