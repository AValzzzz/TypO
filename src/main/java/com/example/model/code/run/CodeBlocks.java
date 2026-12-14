package com.example.model.code.run;

import java.util.ArrayList;
import java.util.List;

import org.fxmisc.richtext.model.Paragraph;
import org.reactfx.util.Either;

import com.example.model.Page;
import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.language.maths.MathObject;
import com.example.view.RichTextArea;

public final class CodeBlocks {
    public record Part(Page page, int paragraph) {
        public RichTextArea editor() {
            return page.getEditor();
        }

        public Paragraph<ParagraphStyle, Either<String, MathObject>, TextStyle> content() {
            return editor().getParagraph(paragraph);
        }

        public int length() {
            return editor().getParagraphLength(paragraph);
        }

        public int offset() {
            return editor().getAbsolutePosition(paragraph, 0);
        }
    }

    public record Line(List<Part> parts) {
        public String text() {
            StringBuilder sb = new StringBuilder();
            for (Part p : parts)
                sb.append(p.content().getText());
            return sb.toString();
        }

        boolean isFence() {
            var first = parts.get(0).content();
            for (int i = 0; i < first.length(); i++)
                if (!Character.isWhitespace(first.charAt(i)))
                    return first.charAt(i) == '`' && text().trim().startsWith("```");
            return parts.size() > 1 && text().trim().startsWith("```");
        }
    }

    public record Block(int open, int close) {
        public boolean contains(int line) {
            return line >= open && line <= close;
        }
    }

    private CodeBlocks() {
    }

    public static List<Line> lines(List<Page> chain) {
        List<Line> lines = new ArrayList<>();
        for (Page p : chain)
            for (int i = 0; i < p.getEditor().getParagraphs().size(); i++) {
                if (i > 0 || lines.isEmpty() || !p.joinsPrevious())
                    lines.add(new Line(new ArrayList<>()));
                lines.get(lines.size() - 1).parts().add(new Part(p, i));
            }
        return lines;
    }

    public static int indexOf(List<Line> lines, Page page, int paragraph) {
        Part part = new Part(page, paragraph);
        for (int i = 0; i < lines.size(); i++)
            if (lines.get(i).parts().contains(part))
                return i;
        return -1;
    }

    public static List<Block> find(List<Line> lines) {
        List<Block> blocks = new ArrayList<>();
        int open = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (!lines.get(i).isFence())
                continue;
            if (open < 0) {
                open = i;
            } else {
                blocks.add(new Block(open, i));
                open = -1;
            }
        }
        return blocks;
    }

    public static Block at(List<Line> lines, int line) {
        for (Block b : find(lines))
            if (b.contains(line))
                return b;
        return null;
    }

    public static String tag(List<Line> lines, Block block) {
        String line = lines.get(block.open()).text().trim();
        String tag = line.length() > 3 ? line.substring(3).trim() : "";
        int end = 0;
        while (end < tag.length() && !Character.isWhitespace(tag.charAt(end)))
            end++;
        return tag.substring(0, end).toLowerCase();
    }

    public static String code(List<Line> lines, Block block) {
        StringBuilder sb = new StringBuilder();
        for (int i = block.open() + 1; i < block.close(); i++) {
            if (i > block.open() + 1)
                sb.append('\n');
            sb.append(lines.get(i).text());
        }
        return sb.toString();
    }
}
