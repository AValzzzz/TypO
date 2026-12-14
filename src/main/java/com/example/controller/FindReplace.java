package com.example.controller;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.example.model.Page;
import com.example.model.i18n.I18n;
import com.example.view.CoalescedTask;
import com.example.view.FindBar;
import com.example.view.Layerable;
import com.example.view.RichTextArea;
import com.example.view.TableOverlay;
import com.example.view.TextBoxOverlay;
import com.example.view.Toast;

import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.shape.Rectangle;

final class FindReplace implements FindBar.Actions {
    private record Match(Page page, RichTextArea area, int start, int end) {
    }

    private record Part(Page page, RichTextArea area, int start, int end) {
    }

    private final List<Page> pages;
    private final PageFlow flow;
    private final FloatingShortcuts objects;
    private final Consumer<Bounds> show;
    private final FindBar bar = new FindBar(this);
    private final Map<Page, Group> marks = new IdentityHashMap<>();
    private final CoalescedTask refresh = new CoalescedTask(this::refresh);

    private Pattern pattern;
    private List<Match> matches = List.of();
    private int current = -1;
    private int from;
    private RichTextArea before;

    FindReplace(List<Page> pages, PageFlow flow, FloatingShortcuts objects, Consumer<Bounds> show) {
        this.pages = pages;
        this.flow = flow;
        this.objects = objects;
        this.show = show;
    }

    FindBar bar() {
        return bar;
    }

    void open(Node focus, boolean withReplace) {
        String selected = "";
        if (focus instanceof RichTextArea area) {
            before = area;
            Page page = flow.focusedPage();
            from = page == null ? 0 : flow.positionOf(page, area.getSelection().getStart());
            String text = area.isSpanning() ? "" : area.getSelectedText();
            if (!text.contains("\n"))
                selected = text;
        }
        bar.open(selected, withReplace);
    }

    void documentChanged() {
        if (bar.isVisible())
            refresh.schedule();
    }

    @Override
    public void search(String text, boolean matchCase) {
        pattern = text.isEmpty() ? null
                : Pattern.compile(Pattern.quote(text),
                        matchCase ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        matches = find();
        current = matches.isEmpty() ? -1 : 0;
        for (int i = 0; i < matches.size(); i++)
            if (matches.get(i).area() == null && matches.get(i).start() >= from) {
                current = i;
                break;
            }
        showMatches(true);
    }

    private void refresh() {
        if (!bar.isVisible())
            return;
        matches = find();
        current = matches.isEmpty() ? -1 : Math.clamp(current, 0, matches.size() - 1);
        showMatches(false);
    }

    private List<Match> find() {
        List<Match> found = new ArrayList<>();
        if (pattern == null)
            return found;
        List<Match> inText = new ArrayList<>();
        Matcher m = pattern.matcher(flow.text());
        while (m.find())
            inText.add(new Match(flow.pageShowing(m.start()), null, m.start(), m.end()));
        int next = 0;
        for (Page page : pages) {
            while (next < inText.size() && inText.get(next).page() == page)
                found.add(inText.get(next++));
            for (Layerable layer : page.getLayers())
                for (RichTextArea area : areas(layer)) {
                    Matcher in = pattern.matcher(area.getText());
                    while (in.find())
                        found.add(new Match(page, area, in.start(), in.end()));
                }
        }
        return found;
    }

    private static List<RichTextArea> areas(Layerable layer) {
        return switch (layer) {
            case TextBoxOverlay box -> List.of(box.getEditor());
            case TableOverlay table -> table.visibleCells();
            default -> List.of();
        };
    }

    @Override
    public void go(int step) {
        if (matches.isEmpty())
            return;
        current = Math.floorMod(current + step, matches.size());
        Match m = matches.get(current);
        if (m.area() == null)
            from = m.start();
        showMatches(true);
    }

    @Override
    public void replace(String replacement) {
        if (current < 0)
            return;
        Match m = matches.get(current);
        replace(m, replacement);
        if (m.area() == null)
            from = m.start() + replacement.length();
        matches = find();
        int next = 0;
        for (int i = 0; i < matches.size(); i++) {
            Match n = matches.get(i);
            if (n.area() == m.area() && n.start() >= m.start() + replacement.length()
                    || i >= current && n.area() != m.area()) {
                next = i;
                break;
            }
        }
        current = matches.isEmpty() ? -1 : next;
        showMatches(true);
    }

    @Override
    public void replaceAll(String replacement) {
        int count = matches.size();
        if (count == 0)
            return;
        objects.edit(() -> {
            for (int i = matches.size() - 1; i >= 0; i--)
                replace(matches.get(i), replacement);
        });
        from = 0;
        refresh();
        Toast.success(I18n.t("find.replaced", count));
    }

    private void replace(Match m, String replacement) {
        if (m.area() == null)
            flow.replaceText(m.start(), m.end(), replacement);
        else
            m.area().replaceKeepingStyle(m.start(), m.end(), replacement);
    }

    @Override
    public void close() {
        if (!bar.isVisible())
            return;
        Match m = current < 0 ? null : matches.get(current);
        bar.hide();
        marks.values().forEach(g -> g.getChildren().clear());
        if (m == null) {
            if (before != null && before.getScene() != null)
                before.requestFocus();
            else if (!pages.isEmpty())
                pages.get(0).getEditor().requestFocus();
        } else if (m.area() == null) {
            flow.select(m.start(), m.end());
        } else if (m.area().isMouseTransparent()) {
            m.area().getParent().requestFocus();
        } else {
            m.area().requestFocus();
            m.area().selectRange(m.start(), m.end());
        }
    }


    private void showMatches(boolean scroll) {
        bar.showCount(current + 1, matches.size());
        marks.keySet().retainAll(pages);
        for (Page page : pages)
            layer(page).getChildren().clear();
        Bounds shown = null;
        for (int i = 0; i < matches.size(); i++)
            for (Part part : parts(matches.get(i)))
                for (Bounds b : part.area().lineBoundsOnScreen(part.start(), part.end())) {
                    mark(part.page(), b, i == current);
                    if (i == current && shown == null)
                        shown = b;
                }
        if (scroll && shown != null)
            show.accept(shown);
    }

    private List<Part> parts(Match m) {
        if (m.area() != null)
            return List.of(new Part(m.page(), m.area(), m.start(), m.end()));
        List<Part> parts = new ArrayList<>();
        for (int i = pages.indexOf(m.page()); i >= 0 && i < pages.size(); i++) {
            RichTextArea editor = pages.get(i).getEditor();
            int start = flow.start(i);
            if (start >= m.end())
                break;
            int a = Math.max(0, m.start() - start), b = Math.min(editor.getLength(), m.end() - start);
            if (b > a)
                parts.add(new Part(pages.get(i), editor, a, b));
        }
        return parts;
    }

    private void mark(Page page, Bounds onScreen, boolean isCurrent) {
        Point2D a = page.getPane().screenToLocal(onScreen.getMinX(), onScreen.getMinY());
        Point2D b = page.getPane().screenToLocal(onScreen.getMaxX(), onScreen.getMaxY());
        if (a == null || b == null)
            return;
        Rectangle r = new Rectangle(a.getX() - 1, a.getY(), b.getX() - a.getX() + 2, b.getY() - a.getY());
        r.setArcWidth(5);
        r.setArcHeight(5);
        r.getStyleClass().add(isCurrent ? "find-current" : "find-match");
        layer(page).getChildren().add(r);
    }

    private Group layer(Page page) {
        Group g = marks.computeIfAbsent(page, p -> {
            Group created = new Group();
            created.setManaged(false);
            created.setMouseTransparent(true);
            created.getProperties().put("noExport", Boolean.TRUE);
            p.getPane().getChildren().add(created);
            return created;
        });
        g.toFront();
        return g;
    }
}
