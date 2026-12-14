package com.example.controller;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import org.fxmisc.richtext.model.RichTextChange;
import org.fxmisc.richtext.model.StyledDocument;
import org.reactfx.util.Either;

import com.example.model.Page;
import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.actions.FormatText;
import com.example.model.io.RichClipboard;
import com.example.model.language.maths.MathObject;
import com.example.view.RichTextArea;

import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

final class PageFlow {
    interface Host {
        Page insertPageAfter(Page page);

        void insertPage(Page page, int index);

        void removePage(Page page);

        void layout(Page page);

        void pagesChanged();

        void caretMoved(RichTextArea editor);

        void textChanged(int position, int removed, int inserted);

        void settled();
    }

    record Deleted(Page page, boolean first, int textBefore, int length, boolean continuation, boolean joined,
            boolean nextContinuation, boolean nextJoined) {
    }

    private record Spot(int page, int offset) {
    }

    private record Caret(Page page, int anchor, int position) {
    }

    private static final int MAX_STEPS_PER_EDIT = 2000;

    private final List<Page> pages;
    private final Host host;
    private final TextHistory history = new TextHistory(this);
    private final PageSelection selection;
    private final Set<Page> dirty = new HashSet<>();
    private boolean scheduled, moving, loading;
    private int steps;

    PageFlow(List<Page> pages, Host host) {
        this.pages = pages;
        this.host = host;
        this.selection = new PageSelection(pages, this);
    }

    void track(Page page) {
        RichTextArea editor = page.getEditor();
        selection.track(page);
        editor.share(new RichTextArea.Shared() {
            @Override
            public void undo() {
                history.undo();
            }

            @Override
            public void redo() {
                history.redo();
            }

            @Override
            public void endUndoStep() {
                history.endStep();
            }

            @Override
            public void copySelection() {
                Text text = textBetween(selection.start(), selection.end());
                RichClipboard.put(text.document(), text.styles());
            }

            @Override
            public void deleteSelection() {
                selection.delete();
            }

            @Override
            public RichTextArea replaceSelection() {
                return selection.replaced();
            }
        });
        editor.richChanges().subscribe(c -> changed(page, c));
        page.setOnObstaclesChanged(() -> {
            steps = 0;
            schedule(page);
        });
        editor.addEventFilter(KeyEvent.KEY_PRESSED, e -> onKey(page, e));
    }

    boolean isBusy() {
        return scheduled;
    }

    void undo() {
        history.undo();
    }

    void redo() {
        history.redo();
    }

    void setLoading(boolean value) {
        loading = value;
        history.clear();
        selection.clear();
    }

    private void changed(Page page, RichTextChange<ParagraphStyle, Either<String, MathObject>, TextStyle> change) {
        if (moving || loading || !pages.contains(page))
            return;
        if (!RichTextArea.isDerivedChange()) {
            steps = 0;
            int position = start(pages.indexOf(page)) + change.getPosition();
            history.record(position, change, page.getEditor());
            host.textChanged(position, change.getRemoved().length(), change.getInserted().length());
            if (!change.getRemoved().getText().equals(change.getInserted().getText()))
                selection.clear();
        }
        schedule(page);
    }

    void schedule(Page page) {
        if (loading)
            return;
        dirty.add(page);
        int i = pages.indexOf(page);
        if (i > 0 && page.isContinuation())
            dirty.add(pages.get(i - 1));
        if (!scheduled) {
            scheduled = true;
            Platform.runLater(this::step);
        }
    }

    private void step() {
        scheduled = false;
        Page next = pages.stream().filter(dirty::contains).findFirst().orElse(null);
        if (next == null) {
            dirty.clear();
            removeDrainedPages();
            host.settled();
            return;
        }
        dirty.remove(next);
        reflow(pages.indexOf(next));
        scheduled = true;
        Platform.runLater(this::step);
    }

    private void reflow(int index) {
        Page page = pages.get(index);
        host.layout(page);
        Caret caret = caret();
        boolean moved;
        moving = true;
        try {
            moved = pushOverflow(index) || (++steps < MAX_STEPS_PER_EDIT && pullUp(index));
        } finally {
            moving = false;
        }
        if (!moved)
            return;
        restore(caret);
        for (int i = pages.indexOf(page) + 1; i < pages.size() && pages.get(i).isContinuation(); i++) {
            dirty.add(pages.get(i));
            if (!pages.get(i).isDrained())
                break;
        }
        host.pagesChanged();
    }

    private void makeRoom(Page page) {
        page.getEditor().makeRoom(page.getObstacles());
    }

    private boolean pushOverflow(int index) {
        boolean pushed = false;
        makeRoom(pages.get(index));
        for (int cut; (cut = pages.get(index).getEditor().findOverflowOffset()) > 0; pushed = true)
            pushDown(index, cut);
        int title = titleAtEnd(index);
        if (title > 0) {
            pushDown(index, title);
            pushed = true;
        }
        return pushed;
    }

    private int titleAtEnd(int index) {
        RichTextArea editor = pages.get(index).getEditor();
        int last = editor.getParagraphs().size() - 1;
        if (nextWithText(index) == null || nextWithText(index).joinsPrevious())
            return -1;
        while (last > 0 && editor.paragraphStyle(last).heading() > 0 && editor.getParagraphLength(last) > 0)
            last--;
        return last == editor.getParagraphs().size() - 1 || last == 0 && editor.paragraphStyle(0).heading() > 0 ? -1
                : editor.getAbsolutePosition(last + 1, 0);
    }

    private void pushDown(int index, int cut) {
        RichTextArea editor = pages.get(index).getEditor();
        Page next = index + 1 < pages.size() ? pages.get(index + 1) : null;
        if (next == null || !next.isContinuation()) {
            next = host.insertPageAfter(pages.get(index));
            next.setFlow(true, true);
        }
        boolean joined = !editor.isParagraphStart(cut);
        var tail = editor.removeTail(cut);
        next.getEditor().prependDocument(tail, next.joinsPrevious());
        next.setFlow(true, joined);
        if (joined)  
            next.getEditor().setParagraphStyle(0, next.getEditor().paragraphStyle(0).withMarker(""));
    }

    private boolean pullUp(int index) {
        Page page = pages.get(index);
        RichTextArea editor = page.getEditor();
        int before = editor.getLength();
        boolean wasDrained = page.isDrained();
        while (true) {
            Page source = nextWithText(index);
            if (source == null)
                break;
            RichTextArea from = source.getEditor();
            host.layout(source);
            from.layout();
            if (!page.isDrained() && !firstLineFits(editor, source))
                break;

            int count = from.paragraphsWithin(editor.freeHeightOnScreen());
            boolean all = count >= from.getParagraphs().size();
            boolean joined = source.joinsPrevious();
            var head = from.removeHead(count);
            source.setFlow(true, all);
            if (page.isDrained()) {
                editor.appendDocument(head, true);
                page.setFlow(true, joined);
            } else {
                editor.appendDocument(head, joined);
            }
            if (pushOverflow(index))
                break;
        }
        return editor.getLength() != before || wasDrained != page.isDrained();
    }

    private static boolean firstLineFits(RichTextArea editor, Page source) {
        RichTextArea from = source.getEditor();
        if (from.firstLineHeightOnScreen() <= editor.freeHeightOnScreen() + 1.5)
            return true;
        double word = from.firstWordWidthOnScreen();
        return source.joinsPrevious() && word > 0 && word + 1 < editor.freeWidthOnScreen();
    }

    private Page nextWithText(int index) {
        for (int i = index + 1; i < pages.size() && pages.get(i).isContinuation(); i++)
            if (!pages.get(i).isDrained())
                return pages.get(i);
        return null;
    }

    private void removeDrainedPages() {
        List<Page> drained = pages.stream()
                .filter(p -> p.isContinuation() && p.isDrained() && p.getLayers().isEmpty()).toList();
        if (drained.isEmpty())
            return;
        Caret caret = caret();
        for (Page p : drained)
            host.removePage(p);
        restore(caret);
        host.pagesChanged();
    }

    List<Page> chainOf(Page page) {
        int from = pages.indexOf(page);
        if (from < 0)
            return List.of(page);
        int to = from + 1;
        while (from > 0 && pages.get(from).isContinuation())
            from--;
        while (to < pages.size() && pages.get(to).isContinuation())
            to++;
        return List.copyOf(pages.subList(from, to));
    }


    void deletePage(Page page) {
        int i = pages.indexOf(page);
        Page next = i + 1 < pages.size() ? pages.get(i + 1) : null;
        Deleted deleted = new Deleted(page, i == 0, endBefore(i), page.getEditor().getLength(),
                page.isContinuation(), page.joinsPrevious(), next != null && next.isContinuation(),
                next != null && next.joinsPrevious());
        int caret = delete(deleted);
        history.recordPageDeletion(deleted);
        placeCaret(caret);
    }

    boolean canDeleteAgain(Deleted d) {
        int i = pages.indexOf(d.page());
        return i >= 0 && pages.size() > 1 && endBefore(i) == d.textBefore()
                && d.page().getEditor().getLength() == d.length();
    }

    int delete(Deleted d) {
        int i = pages.indexOf(d.page());
        int from = start(i);
        selection.clear();
        host.removePage(d.page());
        host.textChanged(from, d.length() + 1, 0);
        if (i < pages.size()) {
            pages.get(i).setFlow(false, false);
            schedule(pages.get(i));
        }
        host.pagesChanged();
        return i < pages.size() ? start(i) : endBefore(i);
    }

    int undelete(Deleted d) {
        int i = d.first() ? 0 : 1;
        while (i < pages.size() && !d.first() && (pages.get(i).isContinuation() || endBefore(i) != d.textBefore()))
            i++;
        host.insertPage(d.page(), i);
        d.page().setFlow(d.continuation(), d.joined());
        if (i + 1 < pages.size())
            pages.get(i + 1).setFlow(d.nextContinuation(), d.nextJoined());
        host.textChanged(start(i), 0, d.length() + 1);
        for (int k = i; k < Math.min(i + 2, pages.size()); k++)
            schedule(pages.get(k));
        host.pagesChanged();
        return start(i);
    }

    private int endBefore(int index) {
        return index == 0 ? 0 : start(index - 1) + pages.get(index - 1).getEditor().getLength();
    }

    int start(int index) {
        int pos = 0;
        for (int i = 0; i < index; i++)
            pos += pages.get(i).getEditor().getLength() + (pages.get(i + 1).joinsPrevious() ? 0 : 1);
        return pos;
    }

    private Spot locate(int position, Page preferred) {
        Spot found = null;
        int from = 0;
        for (int i = 0; i < pages.size(); i++) {
            Page p = pages.get(i);
            if (i > 0 && !p.joinsPrevious())
                from++;
            int len = p.getEditor().getLength();
            if (position >= from && position <= from + len) {
                if (p == preferred)
                    return new Spot(i, position - from);
                if (found == null)
                    found = new Spot(i, position - from);
            }
            from += len;
        }
        int last = pages.size() - 1;
        return found != null ? found : new Spot(last, pages.get(last).getEditor().getLength());
    }

    int length() {
        return endBefore(pages.size());
    }

    int pageAt(int position, Page preferred) {
        return locate(position, preferred).page();
    }

    int positionOf(Page page, int offset) {
        return start(pages.indexOf(page)) + offset;
    }

    Page pageShowing(int position) {
        if (pages.isEmpty())
            return null;
        Spot at = locate(position, null);
        Page next = nextWithText(at.page());
        boolean atEnd = at.offset() == pages.get(at.page()).getEditor().getLength();
        return atEnd && next != null && start(pages.indexOf(next)) == position ? next : pages.get(at.page());
    }

    Page focusedPage() {
        for (Page p : pages) {
            Scene scene = p.getPane().getScene();
            if (scene != null && scene.getFocusOwner() == p.getEditor())
                return p;
        }
        return null;
    }

    RichTextArea focusedEditor() {
        Page page = focusedPage();
        return page == null ? null : page.getEditor();
    }

    void focusAt(Page page, double screenX, double screenY) {
        if (focusedPage() == page)
            return;
        RichTextArea editor = page.getEditor();
        Point2D p = editor.screenToLocal(screenX, screenY);
        editor.requestFocus();
        editor.moveTo(Math.min(editor.hit(p.getX(), p.getY()).getInsertionIndex(), editor.getLength()));
    }

    void goTo(Page page, int offset) {
        int position = positionOf(page, offset);
        selection.select(position, position, page);
        showCaret();
    }

    void showCaret() {
        RichTextArea editor = focusedEditor();
        if (editor != null)
            host.caretMoved(editor);
    }

    private Caret caret() {
        Page page = focusedPage();
        if (page == null)
            return null;
        if (selection.isActive())
            return new Caret(page, selection.anchor(), selection.caret());
        int from = start(pages.indexOf(page));
        return new Caret(page, from + page.getEditor().getAnchor(), from + page.getEditor().getCaretPosition());
    }

    private void restore(Caret caret) {
        if (caret == null || pages.isEmpty())
            return;
        selection.select(caret.anchor(), caret.position(), caret.page());
        if (focusedPage() != caret.page())
            showCaret();
    }

    void placeCaret(int position) {
        selection.select(position, position, pageShowing(position));
        showCaret();
    }

    void replace(int from, int to, StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> text,
            List<ParagraphStyle> styles) {
        Spot a = locate(from, null);
        Spot b = to == from ? a : locate(to, null);
        steps = 0;
        host.textChanged(from, to - from, text.length());
        moving = true;
        try {
            RichTextArea first = pages.get(a.page()).getEditor();
            for (int i = a.page() + 1; i <= b.page(); i++) {
                RichTextArea e = pages.get(i).getEditor();
                e.deleteText(0, i == b.page() ? b.offset() : e.getLength());
                pages.get(i).setFlow(true, true);
            }
            int end = a.page() == b.page() ? b.offset() : first.getLength();
            int paragraph = first.offsetToPosition(a.offset(), RichTextArea.Bias.Forward).getMajor();
            first.replace(a.offset(), end, text);
            first.applyParagraphStyles(paragraph, styles);
            if (b.page() > a.page())
                pages.get(b.page()).getEditor().applyParagraphStyles(0, List.of(styles.get(styles.size() - 1)));
        } finally {
            moving = false;
        }
        for (int i = a.page(); i <= b.page(); i++)
            schedule(pages.get(i));
    }

    private record Text(StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> document,
            List<ParagraphStyle> styles) {
    }

    private Text textBetween(int from, int to) {
        StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> all = null;
        List<ParagraphStyle> styles = new ArrayList<>();
        for (int i = 0; i < pages.size(); i++) {
            RichTextArea e = pages.get(i).getEditor();
            int start = start(i), end = start + e.getLength();
            if (end < from || start > to || pages.get(i).isDrained())
                continue;
            var part = e.subDocument(Math.max(from, start) - start, Math.min(to, end) - start);
            List<ParagraphStyle> partStyles = RichTextArea.stylesOf(part);
            if (all == null) {
                all = part;
            } else if (pages.get(i).joinsPrevious()) {
                all = all.concat(part);
                partStyles = partStyles.subList(1, partStyles.size());
            } else {
                all = all.concat(RichTextArea.plain("\n")).concat(part);
            }
            styles.addAll(partStyles);
        }
        return new Text(all, styles);
    }

    String text() {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            if (i > 0 && !pages.get(i).joinsPrevious())
                all.append('\n');
            all.append(pages.get(i).getEditor().getText());
        }
        return all.toString();
    }

    void select(int from, int to) {
        selection.select(from, to, pageShowing(from));
        showCaret();
    }

    void replaceText(int from, int to, String replacement) {
        Page page = pageShowing(from);
        int offset = from - start(pages.indexOf(page));
        RichTextArea editor = page.getEditor();
        int inPage = Math.min(to - from, editor.getLength() - offset);
        if (inPage < to - from)
            removeRange(from + inPage, to);
        editor.replaceKeepingStyle(offset, offset + inPage, replacement);
    }

    void deleteRange(int from, int to) {
        removeRange(from, to);
        placeCaret(from);
    }

    private void removeRange(int from, int to) {
        for (int i = pages.size() - 1; i > 0; i--) {
            int lineBreak = start(i) - 1;
            if (!pages.get(i).isContinuation() && lineBreak >= from && lineBreak < to) {
                history.recordPageBreakRemoval(lineBreak, pages.get(i));
                pages.get(i).setFlow(true, false);
            }
        }
        Text text = textBetween(from, to);
        replace(from, to, RichTextArea.plain(""), List.of(text.styles().get(0)));
        history.recordRemoval(from, text.document(), text.styles());
    }

    void removePageBreak(int position) {
        steps = 0;
        Page page = pages.get(locate(position + 1, null).page());
        page.setFlow(true, false);
        schedule(page);
    }

    void restorePageBreak(int position, Page page) {
        steps = 0;
        Spot before = locate(position, null);
        Page first = pages.get(before.page());
        Page next = nextWithText(before.page());
        int known = pages.indexOf(page);
        boolean cutsPage = before.offset() < first.getEditor().getLength();
        boolean usable = known < 0 || known > before.page() && (next == null || known <= pages.indexOf(next));
        moving = true;
        try {
            if (!cutsPage && (next == page || !usable)) {
                next.setFlow(false, false);
                schedule(next);
                return;
            }
            Page target = page;
            if (known < 0)
                host.insertPage(page, before.page() + 1);
            else if (!usable)
                target = host.insertPageAfter(first);
            if (cutsPage)
                target.getEditor().prependDocument(first.getEditor().removeTail(before.offset() + 1),
                        target != next || target.joinsPrevious());
            else
                next.setFlow(true, true);
            target.setFlow(false, false);
            schedule(first);
            schedule(target);
        } finally {
            moving = false;
        }
        host.pagesChanged();
    }

    void styleParagraphs(Page page, UnaryOperator<ParagraphStyle> change) {
        for (Page p : selection.formattedPages(page)) {
            RichTextArea e = p.getEditor();
            int first = e.offsetToPosition(e.getSelection().getStart(), RichTextArea.Bias.Forward).getMajor();
            int last = e.offsetToPosition(e.getSelection().getEnd(), RichTextArea.Bias.Forward).getMajor();
            e.updateSelectionParagraphStyle(change);
            int i = pages.indexOf(p);
            for (int k = i; first == 0 && k > 0 && pages.get(k).joinsPrevious(); k--) {
                RichTextArea before = pages.get(k - 1).getEditor();
                int paragraph = before.getParagraphs().size() - 1;
                before.setParagraphStyle(paragraph, e.paragraphStyle(0));
                if (paragraph > 0)
                    break;
            }
            for (int k = i + 1; last == e.getParagraphs().size() - 1 && k < pages.size()
                    && pages.get(k).joinsPrevious(); k++) {
                RichTextArea after = pages.get(k).getEditor();
                after.setParagraphStyle(0, e.paragraphStyle(last));
                if (after.getParagraphs().size() > 1)
                    break;
            }
        }
    }

    void setHeading(Page page, int heading) {
        styleParagraphs(page, s -> s.withHeading(heading));
        for (Page p : selection.formattedPages(page)) {
            RichTextArea e = p.getEditor();
            int first = e.offsetToPosition(e.getSelection().getStart(), RichTextArea.Bias.Forward).getMajor();
            int last = e.offsetToPosition(e.getSelection().getEnd(), RichTextArea.Bias.Forward).getMajor();
            e.styleParagraphText(first, last, s -> ParagraphKeys.headingText(s, heading));
        }
    }

    void format(Page page, UnaryOperator<TextStyle> change) {
        for (Page p : selection.formattedPages(page))
            new FormatText(p, change).execute();
    }

    boolean all(Page page, Function<TextStyle, Boolean> property) {
        return selection.formattedPages(page).stream()
                .allMatch(p -> p.getEditor().commonValue(property).orElse(false));
    }

    boolean hasSelection(Page page) {
        return selection.isActive() || page.hasSelection();
    }

    private void onKey(Page page, KeyEvent e) {
        boolean back = e.getCode() == KeyCode.BACK_SPACE;
        RichTextArea editor = page.getEditor();
        if (e.isConsumed() || !back && e.getCode() != KeyCode.DELETE || e.isAltDown() || e.isMetaDown()
                || !back && e.isShiftDown() || editor.hasSelection())
            return;
        int caret = editor.getCaretPosition();
        int index = pages.indexOf(page);
        if (back ? caret == 0 && deleteBackwards(index) : caret == editor.getLength() && deleteForwards(index))
            e.consume();
    }

    private boolean deleteBackwards(int index) {
        if (index <= 0)
            return false;
        Page page = pages.get(index);
        int position = start(index);
        if (!page.isContinuation()) {
            removePageBreak(position - 1);
            history.recordPageBreakRemoval(position - 1, page);
        } else if (position > 0) {
            deleteOne(position - 1);
        }
        return true;
    }

    private boolean deleteForwards(int index) {
        if (nextWithText(index) == null)
            return false;
        deleteOne(start(index) + pages.get(index).getEditor().getLength());
        return true;
    }

    private void deleteOne(int position) {
        Spot at = locate(position, null);
        RichTextArea editor = pages.get(at.page()).getEditor();
        if (at.offset() == editor.getLength() && nextStartsAt(at.page(), position)) {
            at = new Spot(pages.indexOf(nextWithText(at.page())), 0);
            editor = pages.get(at.page()).getEditor();
        }
        if (at.offset() < editor.getLength()) {
            String text = editor.getText();
            int from = at.offset(), to = from + 1;
            if (Character.isLowSurrogate(text.charAt(from)) && from > 0)
                from--;
            else if (Character.isHighSurrogate(text.charAt(from)) && to < text.length())
                to++;
            editor.deleteText(from, to);
            return;
        }
        Page next = nextWithText(at.page());
        if (next == null)
            return;
        ParagraphStyle kept = editor.paragraphStyle(editor.getParagraphs().size() - 1);
        ParagraphStyle lost = next.getEditor().paragraphStyle(0);
        replace(position, position + 1, RichTextArea.plain(""), List.of(kept));
        history.recordRemoval(position, RichTextArea.plain("\n"), List.of(kept, lost));
    }

    private boolean nextStartsAt(int index, int position) {
        Page next = nextWithText(index);
        return next != null && start(pages.indexOf(next)) == position;
    }
}
