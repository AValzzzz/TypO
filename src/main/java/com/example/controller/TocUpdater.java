package com.example.controller;

import java.util.ArrayList;
import java.util.List;

import com.example.model.Page;
import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.Toc;
import com.example.model.io.PageContent.ParagraphContent;
import com.example.model.io.PageContent.RunContent;
import com.example.model.i18n.I18n;
import com.example.view.CoalescedTask;
import com.example.view.RichTextArea;
import com.example.view.TocView;

import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

final class TocUpdater {
    private record Place(Page page, int offset) {
    }

    private final List<Page> pages;
    private final PageFlow flow;
    private final CoalescedTask task = new CoalescedTask(this::update);

    TocUpdater(List<Page> pages, PageFlow flow) {
        this.pages = pages;
        this.flow = flow;
        TocView.setOnOpen(this::open);
    }

    void schedule() {
        task.schedule();
    }

    void insert(RichTextArea editor) {
        List<ParagraphContent> content = new ArrayList<>();
        if (editor.getCaretColumn() > 0)
            content.add(new ParagraphContent(false));
        ParagraphContent title = new ParagraphContent(false, ParagraphStyle.DEFAULT.withSpaceAfter(6));
        title.runs.add(RunContent.text(I18n.t("toc.title"), TextStyle.DEFAULT.withFontSize(18).withBold(true)));
        ParagraphContent toc = new ParagraphContent(false, ParagraphStyle.DEFAULT.withSpaceAfter(12));
        for (int i = 0; i < Toc.OBJECTS; i++)
            toc.runs.add(RunContent.math(Toc.blank(), TextStyle.DEFAULT));
        content.add(title);
        content.add(toc);
        content.add(new ParagraphContent(false));
        editor.insert(content);
        schedule();
    }

    private List<Toc.Entry> titles(List<Place> places) {
        List<Toc.Entry> titles = new ArrayList<>();
        for (int p = 0; p < pages.size(); p++) {
            RichTextArea e = pages.get(p).getEditor();
            for (int i = 0; i < e.getParagraphs().size(); i++) {
                int level = e.paragraphStyle(i).heading();
                String text = e.getParagraph(i).getText().replace("\uFFFC", "").replace('\t', ' ').strip();
                if (level == 0 || text.isEmpty())
                    continue;
                if (i == 0 && pages.get(p).joinsPrevious() && !titles.isEmpty()) {
                    Toc.Entry cut = titles.remove(titles.size() - 1);
                    titles.add(new Toc.Entry(cut.level(), cut.title() + " " + text, cut.page(), cut.number()));
                    continue;
                }
                titles.add(new Toc.Entry(level, text, p + 1, titles.size()));
                places.add(new Place(pages.get(p), e.getAbsolutePosition(i, 0)));
            }
        }
        return titles;
    }

    void updateNow() {
        update();
    }

    private void update() {
        List<List<Place>> tables = tables();
        if (tables.isEmpty())
            return;
        List<Toc.Entry> titles = titles(new ArrayList<>());
        for (List<Place> table : tables)
            for (int i = 0; i < table.size(); i++) {
                Page page = table.get(i).page();
                double margins = (page.getMargins().left() + page.getMargins().right()) * 72 / 2.54;
                page.getEditor().showInstead(table.get(i).offset(),
                        Toc.object(titles, i, table.size(), page.getPane().getPrefWidth() - margins - 1));
            }
    }

    private List<List<Place>> tables() {
        List<List<Place>> tables = new ArrayList<>();
        for (Page page : pages) {
            RichTextArea e = page.getEditor();
            for (int i = 0; i < e.getParagraphs().size(); i++) {
                List<Integer> columns = e.objectsIn(i, Toc::isToc);
                if (columns.isEmpty())
                    continue;
                if (tables.isEmpty() || i > 0 || !page.joinsPrevious())
                    tables.add(new ArrayList<>());
                int start = e.getAbsolutePosition(i, 0);
                for (int c : columns)
                    tables.get(tables.size() - 1).add(new Place(page, start + c));
            }
        }
        return tables;
    }

    private void open(int number) {
        List<Place> places = new ArrayList<>();
        titles(places);
        if (number < places.size()) {
            Place p = places.get(number);
            flow.goTo(p.page(), p.offset());
        }
    }

    void track(Page page) {
        page.getEditor().addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            RichTextArea editor = page.getEditor();
            KeyCode key = e.getCode();
            boolean back = key == KeyCode.BACK_SPACE || key == KeyCode.LEFT;
            boolean deletes = key == KeyCode.BACK_SPACE || key == KeyCode.DELETE;
            if (e.isConsumed() || editor.hasSelection() || editor.isSpanning() || e.isShiftDown()
                    || !back && key != KeyCode.DELETE && key != KeyCode.RIGHT)
                return;
            int at = flow.positionOf(page, editor.getCaretPosition());
            int[] table = tableAt(back ? at - 1 : at);
            if (table == null)
                return;
            e.consume();
            if (deletes)
                flow.deleteRange(table[0], table[1]);
            else
                flow.placeCaret(back ? table[0] : table[1]);
        });
    }

    private int[] tableAt(int position) {
        for (List<Place> table : tables()) {
            Place first = table.get(0), last = table.get(table.size() - 1);
            int from = flow.positionOf(first.page(), first.offset());
            int to = flow.positionOf(last.page(), last.offset()) + 1;
            if (position >= from && position < to)
                return new int[] { from, to };
        }
        return null;
    }
}