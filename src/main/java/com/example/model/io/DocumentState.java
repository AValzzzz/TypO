package com.example.model.io;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.fxmisc.richtext.model.Paragraph;
import org.fxmisc.richtext.model.StyledSegment;
import org.reactfx.util.Either;

import com.example.model.Page;
import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.Toc;
import com.example.model.language.maths.MathObject;
import com.example.model.settings.AppSettings;
import com.example.model.settings.HeaderFooter;
import com.example.model.settings.Margins;
import com.example.view.Layerable;

public final class DocumentState {
    private record PageState(boolean landscape, Margins margins, boolean continuation, boolean joinsPrevious,
            List<Paragraph<ParagraphStyle, Either<String, MathObject>, TextStyle>> paragraphs, List<String> objects) {

        static PageState of(Page page) {
            List<String> objects = new ArrayList<>();
            for (Layerable layer : page.getLayers())
                objects.add(layer.capture().signature());
            return new PageState(page.getPane().getPrefWidth() > page.getPane().getPrefHeight(), page.getMargins(),
                    page.isContinuation(), page.joinsPrevious(),
                    page.getEditor().getContent().snapshot().getParagraphs(), objects);
        }

        boolean same(PageState o) {
            if (landscape != o.landscape || continuation != o.continuation || joinsPrevious != o.joinsPrevious
                    || !margins.equals(o.margins) || paragraphs.size() != o.paragraphs.size()
                    || !objects.equals(o.objects))
                return false;
            for (int i = 0; i < paragraphs.size(); i++)
                if (!sameParagraph(paragraphs.get(i), o.paragraphs.get(i)))
                    return false;
            return true;
        }
    }

    private record Run(Object content, TextStyle style) {
    }

    private final boolean pageNumbers = AppSettings.getInstance().isShowPageNumbers();
    private final HeaderFooter.Content headerFooter = HeaderFooter.getInstance().get();
    private final List<PageState> pages = new ArrayList<>();

    DocumentState(List<Page> pages) {
        for (Page page : pages)
            this.pages.add(PageState.of(page));
    }

    public boolean same(DocumentState o) {
        if (o == null || pageNumbers != o.pageNumbers || !headerFooter.equals(o.headerFooter) || pages.size() != o.pages.size())
            return false;
        for (int i = 0; i < pages.size(); i++)
            if (!pages.get(i).same(o.pages.get(i)))
                return false;
        return true;
    }

    private static boolean sameParagraph(Paragraph<ParagraphStyle, Either<String, MathObject>, TextStyle> a,
            Paragraph<ParagraphStyle, Either<String, MathObject>, TextStyle> b) {
        return a == b || a.length() == b.length() && look(a).equals(look(b)) && runs(a).equals(runs(b));
    }

    private static ParagraphStyle look(Paragraph<ParagraphStyle, ?, ?> p) {
        return ParagraphStyle.orDefault(p.getParagraphStyle()).chosen();
    }

    private static List<Run> runs(Paragraph<ParagraphStyle, Either<String, MathObject>, TextStyle> p) {
        List<Run> runs = new ArrayList<>();
        for (StyledSegment<Either<String, MathObject>, TextStyle> seg : p.getStyledSegments()) {
            TextStyle style = seg.getStyle().outsideCode().withLink(null);
            Object content = seg.getSegment().isLeft() ? seg.getSegment().getLeft()
                    : Toc.isToc(seg.getSegment().getRight()) ? Toc.blank() : seg.getSegment().getRight();
            if (content.equals(""))
                continue;
            Run last = runs.isEmpty() ? null : runs.get(runs.size() - 1);
            if (last != null && content instanceof String text && last.content() instanceof String before
                    && Objects.equals(last.style(), style))
                runs.set(runs.size() - 1, new Run(before + text, style));
            else
                runs.add(new Run(content, style));
        }
        return runs;
    }
}
