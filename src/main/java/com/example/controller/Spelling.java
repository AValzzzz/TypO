package com.example.controller;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.fxmisc.richtext.model.TwoDimensional.Bias;

import com.example.model.Page;
import com.example.model.SpellChecker;
import com.example.model.SpellChecker.Word;
import com.example.model.i18n.I18n;
import com.example.model.settings.AppSettings;
import com.example.view.CoalescedTask;
import com.example.view.Layerable;
import com.example.view.Nodes;
import com.example.view.RichTextArea;
import com.example.view.TableOverlay;
import com.example.view.TextBoxOverlay;

import javafx.animation.PauseTransition;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.shape.Polyline;
import javafx.util.Duration;

final class Spelling {
    private static final double WAVE = 2;

    private final List<Page> pages;
    private final PageFlow flow;
    private final PauseTransition allSoon = new PauseTransition(Duration.millis(300));
    private final CoalescedTask currentPage = new CoalescedTask(this::showCurrentPage);
    private final SpellChecker checker = new SpellChecker(this::showAll);
    private final Map<Page, Group> marks = new IdentityHashMap<>();
    private final ContextMenu menu = new ContextMenu();

    Spelling(List<Page> pages, PageFlow flow) {
        this.pages = pages;
        this.flow = flow;
        allSoon.setOnFinished(e -> showAll());
        AppSettings.getInstance().spellCheckProperty().addListener((obs, was, is) -> showAll());
    }

    void install(Scene scene) {
        scene.addEventFilter(KeyEvent.KEY_RELEASED, e -> allSoon.playFromStart());
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, e -> allSoon.playFromStart());
        scene.addEventFilter(ScrollEvent.SCROLL, e -> allSoon.playFromStart());
        scene.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, this::onContextMenu);
    }

    void documentChanged() {
        currentPage.schedule();
        allSoon.playFromStart();
    }

    private static boolean isOn() {
        return AppSettings.getInstance().isSpellCheck();
    }

    private void showCurrentPage() {
        Page page = flow.focusedPage();
        if (page != null)
            show(page);
    }

    private void showAll() {
        marks.keySet().retainAll(pages);
        for (Page page : pages)
            if (isNearWindow(page))
                show(page);
    }

    private static boolean isNearWindow(Page page) {
        Scene scene = page.getPane().getScene();
        if (scene == null)
            return false;
        Bounds b = page.getPane().localToScene(page.getPane().getLayoutBounds());
        return b.getMaxY() > -scene.getHeight() && b.getMinY() < 2 * scene.getHeight();
    }

    private void show(Page page) {
        Group layer = marks.get(page);
        if (layer != null)
            layer.getChildren().clear();
        if (!isOn() || page.getPane().getScene() == null)
            return;
        for (RichTextArea area : areas(page))
            for (Word w : mistakes(area))
                if (!area.isFocused() || area.getCaretPosition() != w.end() || area.hasSelection())
                    area.getCharacterBoundsOnScreen(w.start(), w.end()).ifPresent(b -> underline(page, b));
    }

    private List<Word> mistakes(RichTextArea area) {
        List<Word> all = new ArrayList<>();
        int start = 0;
        for (int i = 0; i < area.getParagraphs().size(); i++) {
            if (!area.paragraphStyle(i).codeBlock())
                for (Word w : checker.mistakes(area.getParagraph(i).getText()))
                    all.add(new Word(start + w.start(), start + w.end(), w.text()));
            start += area.getParagraphLength(i) + 1;
        }
        return all;
    }

    private static List<RichTextArea> areas(Page page) {
        List<RichTextArea> areas = new ArrayList<>(List.of(page.getEditor()));
        for (boolean top : new boolean[] { true, false })
            if (page.getMarginTexts().area(top).isVisible())
                areas.add(page.getMarginTexts().area(top));
        for (Layerable layer : page.getLayers())
            switch (layer) {
                case TextBoxOverlay box -> areas.add(box.getEditor());
                case TableOverlay table -> areas.addAll(table.visibleCells());
                default -> {
                }
            }
        return areas;
    }

    private void underline(Page page, Bounds onScreen) {
        Point2D a = page.getPane().screenToLocal(onScreen.getMinX(), onScreen.getMaxY());
        Point2D b = page.getPane().screenToLocal(onScreen.getMaxX(), onScreen.getMaxY());
        if (a == null || b == null)
            return;
        Polyline line = new Polyline();
        boolean up = false;
        for (double x = a.getX(); x <= b.getX(); x += WAVE, up = !up)
            line.getPoints().addAll(x, a.getY() - (up ? WAVE : 0.5));
        line.getStyleClass().add("spell-mistake");
        marks.computeIfAbsent(page, p -> {
            Group created = new Group();
            created.setManaged(false);
            created.setMouseTransparent(true);
            created.getProperties().put("noExport", Boolean.TRUE);
            p.getPane().getChildren().add(created);
            return created;
        }).getChildren().add(line);
    }

    private void onContextMenu(ContextMenuEvent e) {
        menu.hide();
        RichTextArea area = Nodes.ancestor(e.getTarget(), RichTextArea.class);
        if (!isOn() || area == null || area.hasSelection() || e.isKeyboardTrigger())
            return;
        Point2D p = area.screenToLocal(e.getScreenX(), e.getScreenY());
        int at = area.hit(p.getX(), p.getY()).getCharacterIndex().orElse(-1);
        for (Word w : at < 0 ? List.<Word>of() : mistakes(area))
            if (w.start() <= at && at < w.end()) {
                showMenu(area, w, e);
                e.consume();
                return;
            }
    }

    private void showMenu(RichTextArea area, Word word, ContextMenuEvent e) {
        menu.getItems().clear();
        int paragraph = area.offsetToPosition(word.start(), Bias.Forward)
                .getMajor();
        for (String s : checker.suggestions(word.text(), area.getParagraph(paragraph).getText())) {
            MenuItem item = new MenuItem(s);
            item.setMnemonicParsing(false);
            item.getStyleClass().add("spell-suggestion");
            item.setOnAction(a -> {
                area.endUndoStep();
                area.replaceKeepingStyle(word.start(), word.end(), s);
                documentChanged();
            });
            menu.getItems().add(item);
        }
        if (menu.getItems().isEmpty()) {
            MenuItem none = new MenuItem(I18n.t("spell.none"));
            none.setDisable(true);
            menu.getItems().add(none);
        }
        MenuItem learn = new MenuItem(I18n.t("spell.learn"));
        learn.setOnAction(a -> {
            checker.learn(word.text());
            showAll();
        });
        menu.getItems().addAll(new SeparatorMenuItem(), learn);
        menu.show(area, e.getScreenX(), e.getScreenY());
    }
}
