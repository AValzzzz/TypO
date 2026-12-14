package com.example.model.io;

import java.util.ArrayList;
import java.util.List;

import org.fxmisc.richtext.model.Paragraph;
import org.fxmisc.richtext.model.StyledDocument;
import org.fxmisc.richtext.model.StyledSegment;
import org.reactfx.util.Either;

import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.io.PageContent.ParagraphContent;
import com.example.model.io.PageContent.RunContent;
import com.example.model.language.maths.MathObject;
import com.example.model.language.maths.MathSyntax;

import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DataFormat;

public final class RichClipboard {
    private static final String MIME = "application/x-typo-text";
    private static final DataFormat FORMAT = DataFormat.lookupMimeType(MIME) != null
            ? DataFormat.lookupMimeType(MIME)
            : new DataFormat(MIME);

    private RichClipboard() {
    }

    public static void put(StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> text,
            List<ParagraphStyle> styles) {
        List<ParagraphContent> paragraphs = new ArrayList<>();
        StringBuilder plain = new StringBuilder();
        for (Paragraph<ParagraphStyle, Either<String, MathObject>, TextStyle> p : text.getParagraphs()) {
            if (!paragraphs.isEmpty())
                plain.append('\n');
            ParagraphContent content = new ParagraphContent(false, styles.get(paragraphs.size()).chosen());
            for (StyledSegment<Either<String, MathObject>, TextStyle> seg : p.getStyledSegments()) {
                if (seg.getSegment().isLeft()) {
                    content.runs.add(RunContent.text(seg.getSegment().getLeft(), seg.getStyle()));
                    plain.append(seg.getSegment().getLeft());
                } else if (seg.getSegment().getRight().getType() != null) {
                    MathObject math = seg.getSegment().getRight();
                    content.runs.add(RunContent.math(math, seg.getStyle()));
                    if (math.getType().isMath())
                        plain.append(MathSyntax.source(MathSyntax.fromObject(math)));
                }
            }
            paragraphs.add(content);
        }
        ClipboardContent content = new ClipboardContent();
        content.putString(plain.toString());
        content.put(FORMAT, CellCodec.serialize(paragraphs));
        Clipboard.getSystemClipboard().setContent(content);
    }

    public static List<ParagraphContent> get() {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        return clipboard.hasContent(FORMAT) && clipboard.getContent(FORMAT) instanceof String s
                ? CellCodec.parse(s)
                : List.of();
    }
}
