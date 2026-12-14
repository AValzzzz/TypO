package com.example.controller;

import java.util.List;

import com.example.model.Page;
import com.example.view.Nodes;
import com.example.view.RichTextArea;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.IndexRange;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;

final class PageSelection {
    private static final KeyCombination SELECT_ALL = new KeyCodeCombination(KeyCode.A, KeyCombination.SHORTCUT_DOWN);

    private record Target(int position, Page page) {
    }

    private final List<Page> pages;
    private final PageFlow flow;
    private boolean active, applying;
    private int anchor, caret;

    private Page pressedPage;
    private int pressedAt;
    private boolean dragging;

    PageSelection(List<Page> pages, PageFlow flow) {
        this.pages = pages;
        this.flow = flow;
    }

    void track(Page page) {
        Pane pane = page.getPane();
        RichTextArea editor = page.getEditor();
        pane.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (concerns(editor, e))
                onPressed(page, e);
        });
        pane.addEventFilter(KeyEvent.KEY_TYPED, e -> {
            if (active && concerns(editor, e) && !e.isShortcutDown() && !e.getCharacter().isEmpty()
                    && !Character.isISOControl(e.getCharacter().charAt(0)))
                replaceWith(editor, e);
        });
        pane.addEventFilter(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, e -> {
            if (!active || !concerns(editor, e))
                return;
            if (e.getCommitted().isEmpty())
                e.consume();
            else
                replaceWith(editor, e);
        });
        pane.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (concerns(editor, e) && e.getButton() == MouseButton.PRIMARY)
                onMousePressed(page, e);
        });
        pane.addEventFilter(MouseEvent.MOUSE_DRAGGED, e -> {
            if (concerns(editor, e) && e.isPrimaryButtonDown())
                onMouseDragged(e);
        });
        pane.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            if (dragging) {
                int from = anchor, to = caret;
                Platform.runLater(() -> select(from, to, null));
            }
            dragging = false;
            pressedPage = null;
        });
        editor.focusedProperty().addListener((obs, was, is) -> {
            if (is && !applying)
                keepOnly(page);
        });
    }

    private static boolean concerns(RichTextArea editor, Event e) {
        return Nodes.ancestor(e.getTarget(), RichTextArea.class) == editor;
    }

    boolean isActive() {
        return active;
    }

    int anchor() {
        return anchor;
    }

    int caret() {
        return caret;
    }

    int start() {
        return Math.min(anchor, caret);
    }

    int end() {
        return Math.max(anchor, caret);
    }

    List<Page> formattedPages(Page page) {
        return active ? pages.stream().filter(Page::hasSelection).toList() : List.of(page);
    }

    void clear() {
        setActive(false);
    }

    private void setActive(boolean value) {
        active = value;
        for (Page p : pages)
            p.getEditor().setSpanning(value);
    }

    private void keepOnly(Page page) {
        setActive(false);
        for (Page p : pages)
            if (p != page && p.hasSelection())
                p.getEditor().deselect();
    }

    void select(int from, int to, Page preferred) {
        if (pages.isEmpty())
            return;
        Target at = new Target(to, preferred);
        int caretPage = flow.pageAt(at.position(), at.page());
        boolean several = from != to && flow.pageAt(from, pages.get(caretPage)) != caretPage;
        applying = true;
        try {
            anchor = from;
            caret = to;
            setActive(several);
            for (int i = 0; i < pages.size(); i++) {
                RichTextArea e = pages.get(i).getEditor();
                int start = flow.start(i);
                int a = Math.clamp(from - start, 0, e.getLength());
                int c = Math.clamp(to - start, 0, e.getLength());
                if (e.getAnchor() != a || e.getCaretPosition() != c) {
                    if (i == caretPage || a != c)
                        e.selectRange(a, c);
                    else if (e.getSelection().getLength() > 0)
                        e.deselect();
                }
            }
            RichTextArea editor = pages.get(caretPage).getEditor();
            if (editor.getScene() != null && editor.getScene().getFocusOwner() != editor)
                editor.requestFocus();
        } finally {
            applying = false;
        }
    }

    private void go(Target target, boolean extend, int from) {
        select(extend ? from : target.position(), target.position(), target.page());
        flow.showCaret();
    }

    private void onPressed(Page page, KeyEvent e) {
        if (e.isConsumed())
            return;
        RichTextArea editor = page.getEditor();
        int index = pages.indexOf(page);
        KeyCode key = e.getCode();
        boolean shift = e.isShiftDown();

        if (SELECT_ALL.match(e)) {
            select(0, flow.length(), null);
            e.consume();
            return;
        }
        int from = active ? anchor : flow.start(index) + editor.getAnchor();
        if (e.isShortcutDown() && (key == KeyCode.HOME || key == KeyCode.END)) {
            go(new Target(key == KeyCode.HOME ? 0 : flow.length(), null), shift, from);
            e.consume();
            return;
        }
        if (active) {
            if (key == KeyCode.ENTER || key == KeyCode.TAB) {
                replaceWith(editor, e);
                return;
            }
            if (key == KeyCode.BACK_SPACE || key == KeyCode.DELETE && !shift) {
                delete();
                e.consume();
                return;
            }
            if (key.isNavigationKey() && !shift) {
                int to = key == KeyCode.LEFT ? start() : key == KeyCode.RIGHT ? end() : caret;
                go(new Target(to, null), false, to);
                if (key == KeyCode.LEFT || key == KeyCode.RIGHT) {
                    e.consume();
                    return;
                }
            }
        }
        if (!key.isArrowKey() || e.isAltDown())
            return;
        boolean drops = !shift && !active && editor.hasSelection() && (key == KeyCode.LEFT || key == KeyCode.RIGHT);
        Target target = drops ? null : beyond(index, key);
        if (target != null) {
            go(target, shift, from);
            e.consume();
        } else {
            boolean extending = active && shift;
            Platform.runLater(() -> {
                if (extending && active && pages.contains(page))
                    select(from, flow.start(pages.indexOf(page)) + editor.getCaretPosition(), page);
                flow.showCaret();
            });
        }
    }

    private Target beyond(int index, KeyCode key) {
        RichTextArea e = pages.get(index).getEditor();
        int at = e.getCaretPosition();
        int paragraph = e.getCurrentParagraph(), column = e.getCaretColumn();
        boolean back = key == KeyCode.LEFT || key == KeyCode.KP_LEFT || key == KeyCode.UP || key == KeyCode.KP_UP;
        boolean sideways = key == KeyCode.LEFT || key == KeyCode.KP_LEFT || key == KeyCode.RIGHT
                || key == KeyCode.KP_RIGHT;
        boolean leaves;
        if (sideways)
            leaves = at == (back ? 0 : e.getLength());
        else if (back)
            leaves = paragraph == 0 && e.lineIndex(0, column) == 0;
        else
            leaves = paragraph == e.getParagraphs().size() - 1
                    && e.lineIndex(paragraph, column) == e.getParagraphLinesCount(paragraph) - 1;
        if (!leaves)
            return null;
        int other = index + (back ? -1 : 1);
        while (other >= 0 && other < pages.size() && pages.get(other).isDrained())
            other += back ? -1 : 1;
        if (other < 0 || other >= pages.size())
            return null;

        Page page = pages.get(other);
        RichTextArea to = page.getEditor();
        int start = flow.start(other);
        if (sideways) {
            boolean joined = flow.start(index) == start + to.getLength() || start == flow.start(index) + e.getLength();
            int step = joined ? 1 : 0;
            int offset = back ? to.getLength() - step : step;
            if (joined && offset > 0 && offset < to.getLength()
                    && Character.isLowSurrogate(to.getText().charAt(offset)))
                offset += back ? -1 : 1;
            return new Target(start + Math.clamp(offset, 0, to.getLength()), page);
        }
        Bounds caretBounds = e.caretBoundsNow().orElse(null);
        Bounds line = to.getParagraphBoundsOnScreen(back ? to.getParagraphs().size() - 1 : 0).orElse(null);
        if (caretBounds == null || line == null)
            return new Target(start + (back ? to.getLength() : 0), page);
        Point2D p = to.screenToLocal(caretBounds.getMinX(), back ? line.getMaxY() - 3 : line.getMinY() + 3);
        return new Target(start + hit(to, p), page);
    }

    private static int hit(RichTextArea editor, Point2D local) {
        return Math.min(editor.hit(local.getX(), local.getY()).getInsertionIndex(), editor.getLength());
    }

    void delete() {
        int from = start(), to = end();
        clear();
        flow.deleteRange(from, to);
    }

    RichTextArea replaced() {
        delete();
        return flow.focusedEditor();
    }

    private void replaceWith(RichTextArea editor, Event e) {
        RichTextArea target = replaced();
        if (target != editor && target != null) {
            e.consume();
            Event.fireEvent(target, e.copyFor(target, target));
        }
    }

    private void onMousePressed(Page page, MouseEvent e) {
        RichTextArea editor = page.getEditor();
        int offset = hit(editor, editor.screenToLocal(e.getScreenX(), e.getScreenY()));
        int position = flow.start(pages.indexOf(page)) + offset;
        dragging = false;
        pressedPage = null;

        if (e.isShiftDown()) {
            Page focused = flow.focusedPage();
            if (focused != null && (active || focused != page)) {
                int from = active ? anchor : flow.start(pages.indexOf(focused)) + focused.getEditor().getAnchor();
                select(from, position, page);
                e.consume();
            }
            return;
        }
        if (active) {
            clear();
            for (Page p : pages)
                p.getEditor().deselect();
        }
        IndexRange selected = editor.getSelection();
        boolean movesText = selected.getLength() > 0 && offset >= selected.getStart() && offset < selected.getEnd();
        if (!movesText) {
            pressedPage = page;
            pressedAt = position;
        }
    }

    private void onMouseDragged(MouseEvent e) {
        if (pressedPage == null || !pages.contains(pressedPage))
            return;
        Page over = pageNear(e.getSceneX(), e.getSceneY());
        if (over == null || over == pressedPage && !dragging)
            return;
        dragging = true;
        RichTextArea editor = over.getEditor();
        Point2D p = editor.screenToLocal(e.getScreenX(), e.getScreenY());
        double y = Math.clamp(p.getY(), 0, Math.max(0, editor.getHeight() - 1));
        select(pressedAt, flow.start(pages.indexOf(over)) + hit(editor, new Point2D(p.getX(), y)), over);
        flow.showCaret();
        e.consume();
    }

    private Page pageNear(double sceneX, double sceneY) {
        Page nearest = null;
        double best = Double.MAX_VALUE;
        for (Page p : pages) {
            Node pane = p.getPane();
            Point2D local = pane.sceneToLocal(sceneX, sceneY);
            double height = p.getPane().getHeight();
            double distance = local.getY() < 0 ? -local.getY() : Math.max(0, local.getY() - height);
            if (distance < best && !p.isDrained()) {
                best = distance;
                nearest = p;
            }
        }
        return nearest;
    }
}
