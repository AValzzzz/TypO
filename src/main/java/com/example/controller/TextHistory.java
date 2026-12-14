package com.example.controller;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.fxmisc.richtext.model.RichTextChange;
import org.fxmisc.richtext.model.StyledDocument;
import org.reactfx.util.Either;

import com.example.model.Page;
import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.language.maths.MathObject;
import com.example.view.RichTextArea;

import javafx.application.Platform;

final class TextHistory {
    private static final int MAX_ENTRIES = 1000;
    private static final long MERGE_NANOS = 500_000_000L;

    private record Piece(StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> text,
            List<ParagraphStyle> styles) {
        int length() {
            return text.length();
        }
    }

    private sealed interface Edit {
    }

    private record TextEdit(int position, Piece removed, Piece inserted) implements Edit {
    }

    private record PageBreakEdit(int position, Page page) implements Edit {
    }

    private record PageDeletion(PageFlow.Deleted deleted) implements Edit {
    }

    private static final class Entry {
        final List<Edit> edits = new ArrayList<>();
        long time;
    }

    private final PageFlow flow;
    private final Deque<Entry> undo = new ArrayDeque<>();
    private final Deque<Entry> redo = new ArrayDeque<>();
    private Entry open;

    TextHistory(PageFlow flow) {
        this.flow = flow;
    }

    void clear() {
        undo.clear();
        redo.clear();
        open = null;
    }

    void endStep() {
        open = null;
        if (!undo.isEmpty())
            undo.peek().time = 0;
    }

    void record(int position, RichTextChange<ParagraphStyle, Either<String, MathObject>, TextStyle> change,
            RichTextArea editor) {
        int at = change.getPosition();
        var inserted = editor.subDocument(at, at + change.getInserted().length());
        add(new TextEdit(position, new Piece(change.getRemoved(), RichTextArea.stylesOf(change.getRemoved())),
                new Piece(inserted, RichTextArea.stylesOf(inserted))));
    }

    void recordRemoval(int position, StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> removed,
            List<ParagraphStyle> styles) {
        add(new TextEdit(position, new Piece(removed, styles),
                new Piece(RichTextArea.plain(""), List.of(styles.get(0)))));
    }

    void recordPageBreakRemoval(int position, Page page) {
        add(new PageBreakEdit(position, page));
    }

    void recordPageDeletion(PageFlow.Deleted deleted) {
        add(new PageDeletion(deleted));
    }

    private void add(Edit edit) {
        redo.clear();
        long now = System.nanoTime();
        if (open == null) {
            Entry last = undo.peek();
            if (last != null && now - last.time < MERGE_NANOS && continues(last, edit)) {
                open = last;
            } else {
                open = new Entry();
                undo.push(open);
                if (undo.size() > MAX_ENTRIES)
                    undo.removeLast();
            }
            Entry mine = open;
            Platform.runLater(() -> {
                if (open == mine)
                    open = null;
            });
        }
        open.edits.add(edit);
        open.time = now;
    }

    private static boolean continues(Entry entry, Edit edit) {
        if (!(entry.edits.get(entry.edits.size() - 1) instanceof TextEdit a) || !(edit instanceof TextEdit b))
            return false;
        boolean typing = a.removed().length() == 0 && b.removed().length() == 0
                && b.position() == a.position() + a.inserted().length();
        boolean erasing = a.inserted().length() == 0 && b.inserted().length() == 0
                && (b.position() == a.position() || b.position() + b.removed().length() == a.position());
        return typing || erasing;
    }

    void undo() {
        Entry e = undo.poll();
        if (e == null)
            return;
        open = null;
        int caret = 0;
        for (int i = e.edits.size() - 1; i >= 0; i--)
            caret = switch (e.edits.get(i)) {
                case TextEdit t -> swap(t.position(), t.inserted(), t.removed());
                case PageBreakEdit b -> {
                    flow.restorePageBreak(b.position(), b.page());
                    yield b.position() + 1;
                }
                case PageDeletion d -> flow.undelete(d.deleted());
            };
        e.time = 0;
        redo.push(e);
        flow.placeCaret(caret);
    }

    void redo() {
        Entry e = redo.poll();
        if (e == null)
            return;
        if (e.edits.stream().anyMatch(x -> x instanceof PageDeletion d && !flow.canDeleteAgain(d.deleted()))) {
            redo.clear();
            return;
        }
        open = null;
        int caret = 0;
        for (Edit edit : e.edits)
            caret = switch (edit) {
                case TextEdit t -> swap(t.position(), t.removed(), t.inserted());
                case PageBreakEdit b -> {
                    flow.removePageBreak(b.position());
                    yield b.position() + 1;
                }
                case PageDeletion d -> flow.delete(d.deleted());
            };
        undo.push(e);
        flow.placeCaret(caret);
    }

    private int swap(int position, Piece from, Piece to) {
        flow.replace(position, position + from.length(), to.text(), to.styles());
        return position + to.length();
    }
}
