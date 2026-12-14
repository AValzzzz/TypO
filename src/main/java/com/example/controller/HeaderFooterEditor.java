package com.example.controller;

import java.util.List;
import java.util.function.Consumer;

import com.example.model.Page;
import com.example.model.TextStyle;
import com.example.model.i18n.I18n;
import com.example.model.io.CellCodec;
import com.example.model.io.PageContent.ParagraphContent;
import com.example.model.io.PageContent.RunContent;
import com.example.model.language.maths.MathObject;
import com.example.model.language.maths.MathObject.Type;
import com.example.model.settings.HeaderFooter;
import com.example.view.Nodes;
import com.example.view.MarginTexts;
import com.example.view.RichTextArea;
import com.example.view.TextFormatMenu;

import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;

final class HeaderFooterEditor {
    private final List<Page> pages;
    private final Consumer<RichTextArea> textSetup;
    private final Runnable changed;
    private final Consumer<Page> roomChanged;
    private final PauseTransition copySoon = new PauseTransition(Duration.millis(400));
    private final ContextMenu menu = new ContextMenu();
    private Page editedPage;
    private boolean editedTop;

    HeaderFooterEditor(List<Page> pages, Consumer<RichTextArea> textSetup, Runnable changed,
            Consumer<Page> roomChanged) {
        this.pages = pages;
        this.textSetup = textSetup;
        this.changed = changed;
        this.roomChanged = roomChanged;
        copySoon.setOnFinished(e -> showEverywhere());
    }

    private static HeaderFooter.Content content() {
        return HeaderFooter.getInstance().get();
    }

    void track(Page page) {
        MarginTexts texts = page.getMarginTexts();
        texts.setOnRoomChanged(() -> roomChanged.accept(page));
        for (boolean top : new boolean[] { true, false }) {
            RichTextArea area = texts.area(top);
            textSetup.accept(area);
            area.richChanges().subscribe(c -> {
                if (!RichTextArea.isDerivedChange() && editedPage == page)
                    keep(area, top);
            });
            area.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
                if (e.getCode() == KeyCode.ESCAPE) {
                    stop();
                    page.getEditor().requestFocus();
                    e.consume();
                }
            });
            area.addEventHandler(ContextMenuEvent.CONTEXT_MENU_REQUESTED, e -> {
                showMenu(area, e);
                e.consume();
            });
        }
        page.getPane().addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() != MouseButton.PRIMARY || e.getClickCount() != 2
                    || Nodes.ancestor(e.getTarget(), RichTextArea.class) != page.getEditor())
                return;
            double y = page.getPane().sceneToLocal(e.getSceneX(), e.getSceneY()).getY();
            if (texts.isTop(y) || texts.isBottom(y)) {
                edit(page, texts.isTop(y));
                e.consume();
            }
        });
        page.getPane().sceneProperty().addListener((obs, o, scene) -> {
            if (scene != null && scene.getProperties().putIfAbsent("headerFooter", Boolean.TRUE) == null)
                scene.focusOwnerProperty().addListener((f, was, is) -> {
                    if (editedPage != null && is != editedPage.getMarginTexts().area(editedTop))
                        stop();
                });
        });
        show(page);
    }

    static boolean contains(Page page, Object target) {
        RichTextArea area = Nodes.ancestor(target, RichTextArea.class);
        return area != null && (area == page.getMarginTexts().area(true) || area == page.getMarginTexts().area(false));
    }

    void edit(Page page, boolean top) {
        stop();
        editedPage = page;
        editedTop = top;
        page.getMarginTexts().edit(top);
        RichTextArea area = page.getMarginTexts().area(top);
        area.moveTo(area.getLength());
        area.getUndoManager().forgetHistory();
    }

    void stop() {
        if (editedPage == null)
            return;
        Page page = editedPage;
        editedPage = null;
        page.getMarginTexts().stopEditing();
        showEverywhere();
    }

    private void keep(RichTextArea area, boolean top) {
        boolean blank = area.getLength() == 0;
        HeaderFooter.getInstance().set(content().withText(top, blank ? "" : general(CellCodec.encode(area))));
        copySoon.playFromStart();
        changed.run();
    }

    private static String general(String encoded) {
        return numbered(encoded, "1", "1");
    }

    private static String numbered(String encoded, String page, String count) {
        List<ParagraphContent> paragraphs = CellCodec.parse(encoded);
        for (ParagraphContent p : paragraphs)
            p.runs.replaceAll(run -> !run.isMath() ? run
                    : run.math.getType() == Type.PAGE_NUMBER ? RunContent.math(number(page), run.style)
                            : run.math.getType() == Type.PAGE_COUNT
                                    ? RunContent.math(new MathObject(Type.PAGE_COUNT, count), run.style)
                                    : run);
        return CellCodec.serialize(paragraphs);
    }

    private static MathObject number(String page) {
        return new MathObject(Type.PAGE_NUMBER, page);
    }

    void showEverywhere() {
        copySoon.stop();
        for (Page p : pages)
            show(p);
    }

    private void show(Page page) {
        int index = pages.indexOf(page);
        boolean hidden = index == 0 && content().hiddenOnFirst();
        for (boolean top : new boolean[] { true, false }) {
            if (page == editedPage && top == editedTop)
                continue;
            RichTextArea area = page.getMarginTexts().area(top);
            String text = content().text(top);
            String wanted = text.isEmpty() ? ""
                    : numbered(text, String.valueOf(index + 1), String.valueOf(pages.size()));
            if (!wanted.equals(area.getProperties().put("shown", wanted)))
                area.derive(() -> CellCodec.decode(wanted, area));
            page.getMarginTexts().show(top, !text.isEmpty() && !hidden);
        }
    }

    private void showMenu(RichTextArea area, ContextMenuEvent e) {
        menu.hide();
        menu.getItems().clear();
        ContextMenu shown = menu;
        if (area.hasSelection()) {
            shown = TextFormatMenu.ofObject(area);
        } else {
            MenuItem number = new MenuItem(I18n.t("margin.pageNumber"));
            number.setOnAction(a -> insert(area, Type.PAGE_NUMBER));
            MenuItem count = new MenuItem(I18n.t("margin.pageCount"));
            count.setOnAction(a -> insert(area, Type.PAGE_COUNT));
            CheckMenuItem first = new CheckMenuItem(I18n.t("margin.hideFirst"));
            first.setSelected(content().hiddenOnFirst());
            first.setOnAction(a -> {
                HeaderFooter.getInstance().set(content().withHiddenOnFirst(first.isSelected()));
                showEverywhere();
                changed.run();
            });
            menu.getItems().addAll(number, count, new SeparatorMenuItem(), first, new SeparatorMenuItem(),
                    TextFormatMenu.submenu(menu, area));
        }
        shown.show((Node) area, e.getScreenX(), e.getScreenY());
    }

    private void insert(RichTextArea area, Type type) {
        String value = String.valueOf(type == Type.PAGE_COUNT ? pages.size() : pages.indexOf(editedPage) + 1);
        TextStyle style = area.typingStyle();
        int at = area.getCaretPosition();
        area.insertMathObject(at, new MathObject(type, value), style);
    }
}
