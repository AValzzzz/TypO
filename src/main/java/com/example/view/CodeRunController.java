package com.example.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.fxmisc.richtext.model.TwoDimensional.Bias;

import com.example.model.Page;
import com.example.model.code.run.CodeBlocks;
import com.example.model.code.run.CodeBlocks.Block;
import com.example.model.code.run.CodeBlocks.Line;
import com.example.model.code.run.CodeBlocks.Part;
import com.example.model.code.run.CodeRunner;
import com.example.model.i18n.I18n;

import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.Pane;

public class CodeRunController {
    public interface Document {
        List<Page> chainOf(Page page);

        int positionOf(Page page, int offset);

        Page pageAt(int position);
    }

    private static boolean approved;

    public static void resetApproval() {
        approved = false;
    }

    private final class Entry {
        final CodeOutputOverlay overlay = new CodeOutputOverlay();
        int anchor;
        int generation;
        CodeRunner.Execution execution;

        void stop() {
            if (execution != null)
                execution.stop();
        }
    }

    private final Document document;
    private final List<Entry> entries = new ArrayList<>();
    private boolean repositionScheduled;

    public CodeRunController(Document document) {
        this.document = document;
    }

    public void track(Page page) {
        page.getPane().widthProperty().addListener((obs, o, n) -> scheduleReposition());
        page.getPane().heightProperty().addListener((obs, o, n) -> scheduleReposition());
    }

    public void textChanged(int position, int removed, int inserted) {
        for (Entry e : entries) {
            if (e.anchor >= position + removed)
                e.anchor += inserted - removed;
            else if (e.anchor > position)
                e.anchor = position;
        }
        scheduleReposition();
    }

    public void closeAll() {
        for (Entry e : new ArrayList<>(entries))
            dispose(e);
    }

    public List<MenuItem> contextItems(Page page, double screenX, double screenY) {
        RichTextArea editor = page.getEditor();
        Point2D p = editor.screenToLocal(screenX, screenY);
        if (p == null)
            return List.of();
        int offset = Math.min(editor.hit(p.getX(), p.getY()).getInsertionIndex(), editor.getLength());
        int paragraph = editor.offsetToPosition(offset, Bias.Forward).getMajor();
        List<Line> lines = CodeBlocks.lines(document.chainOf(page));
        Block block = CodeBlocks.at(lines, CodeBlocks.indexOf(lines, page, paragraph));
        if (block == null)
            return List.of();

        String name = CodeRunner.displayName(CodeBlocks.tag(lines, block));
        MenuItem item = new MenuItem(name != null
                ? I18n.t("code.run", name)
                : I18n.t("code.runUnsupported"));
        item.setDisable(name == null);
        item.setOnAction(e -> run(page, lines, block));
        return List.of(new SeparatorMenuItem(), item);
    }

    private void run(Page page, List<Line> lines, Block block) {
        String tag = CodeBlocks.tag(lines, block);
        String name = CodeRunner.displayName(tag);
        if (name == null || !confirm(page))
            return;

        String code = CodeBlocks.code(lines, block);
        Part fence = lines.get(block.close()).parts().get(0);
        int anchor = document.positionOf(fence.page(), fence.offset());
        Entry entry = entries.stream().filter(e -> e.anchor == anchor).findFirst().orElseGet(() -> create(anchor));

        entry.stop();
        int generation = ++entry.generation;
        entry.overlay.begin(name);
        Motion.fadeSlideIn(entry.overlay, -10, 0);
        entry.overlay.setCollapsed(false);
        scheduleReposition();

        entry.execution = CodeRunner.run(tag, code,
                chunk -> Platform.runLater(() -> {
                    if (entry.generation == generation)
                        entry.overlay.append(chunk);
                }),
                result -> Platform.runLater(() -> {
                    if (entry.generation == generation)
                        entry.overlay.finish(result);
                }));
    }

    private Entry create(int anchor) {
        Entry entry = new Entry();
        entry.anchor = anchor;
        entry.overlay.setOnStop(entry::stop);
        entry.overlay.setOnClose(() -> dispose(entry));
        entries.add(entry);
        return entry;
    }

    private void dispose(Entry entry) {
        entry.generation++;
        entry.stop();
        if (entry.overlay.getParent() instanceof Pane pane)
            pane.getChildren().remove(entry.overlay);
        entries.remove(entry);
    }

    private boolean confirm(Page page) {
        if (approved)
            return true;
        ButtonType run = new ButtonType(I18n.t("code.confirm.button"), ButtonData.OK_DONE);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, I18n.t("code.confirm.content"), run, ButtonType.CANCEL);
        alert.setTitle(I18n.t("code.confirm.title"));
        alert.setHeaderText(I18n.t("code.confirm.header"));
        if (page.getPane().getScene() != null)
            alert.initOwner(page.getPane().getScene().getWindow());
        approved = alert.showAndWait().filter(b -> b == run).isPresent();
        return approved;
    }

    public void scheduleReposition() {
        if (repositionScheduled || entries.isEmpty())
            return;
        repositionScheduled = true;
        Platform.runLater(() -> {
            repositionScheduled = false;
            reposition();
        });
    }

    private int closingFence(Page page, int anchor) {
        RichTextArea editor = page.getEditor();
        int offset = anchor - document.positionOf(page, 0);
        if (offset < 0 || offset > editor.getLength())
            return -1;
        int paragraph = editor.offsetToPosition(offset, Bias.Forward).getMajor();
        List<Line> lines = CodeBlocks.lines(document.chainOf(page));
        int line = CodeBlocks.indexOf(lines, page, paragraph);
        Block block = CodeBlocks.at(lines, line);
        return block != null && block.close() == line ? paragraph : -1;
    }

    private void reposition() {
        for (Entry e : new ArrayList<>(entries)) {
            Page page = document.pageAt(e.anchor);
            int paragraph = page == null ? -1 : closingFence(page, e.anchor);
            if (paragraph < 0) {
                dispose(e);
                continue;
            }
            RichTextArea editor = page.getEditor();
            Pane pane = page.getPane();
            if (e.overlay.getParent() != pane) {
                if (e.overlay.getParent() instanceof Pane old)
                    old.getChildren().remove(e.overlay);
                pane.getChildren().add(e.overlay);
            }
            Bounds editorBounds = pane.sceneToLocal(editor.localToScene(editor.getBoundsInLocal()));
            Insets in = editor.getInsets();
            double left = Math.max(0, editorBounds.getMinX() + in.getLeft());
            double right = Math.min(pane.getWidth(), editorBounds.getMaxX() - in.getRight());
            double width = Math.max(100, right - left);

            Optional<Bounds> bounds = editor.getParagraphBoundsOnScreen(paragraph);
            if (bounds.isEmpty()) {
                e.overlay.setVisible(false);
                continue;
            }

            double bottomScreen = bounds.get().getMaxY();
            int fenceLength = editor.getParagraphLength(paragraph);
            if (fenceLength > 0) {
                Optional<Bounds> text = editor.getCharacterBoundsOnScreen(
                        editor.getAbsolutePosition(paragraph, 0), editor.getAbsolutePosition(paragraph, fenceLength));
                if (text.isPresent())
                    bottomScreen = Math.min(bottomScreen, text.get().getMaxY() + 2);
            }

            Point2D bottom = pane.screenToLocal(bounds.get().getMinX(), bottomScreen);
            if (bottom == null) {
                e.overlay.setVisible(false);
                continue;
            }

            double y = bottom.getY();
            double available = Math.max(40, pane.getHeight() - y);

            e.overlay.setMinWidth(width);
            e.overlay.setPrefWidth(width);
            e.overlay.setMaxWidth(width);
            e.overlay.setMaxHeight(available);
            e.overlay.setLayoutX(left);
            e.overlay.setLayoutY(y);
            e.overlay.setVisible(true);
        }
    }
}
