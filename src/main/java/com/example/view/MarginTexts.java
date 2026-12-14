package com.example.view;

import com.example.model.i18n.I18n;
import com.example.model.settings.AppSettings;
import com.example.model.settings.Margins;

import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Line;

public final class MarginTexts {
    private static final double EDGE = 8, FAR_EDGE = 28, GAP = 8;
    private static final double NUMBER_SPACE = 26;

    private final Pane pane;
    private final RichTextArea body;
    private final RichTextArea header = new RichTextArea();
    private final RichTextArea footer = new RichTextArea();
    private final Line border = new Line();
    private final Label hint = new Label();
    private final CoalescedTask place = new CoalescedTask(this::place);
    private final ChangeListener<Boolean> numbersListener = (obs, o, n) -> place.schedule();
    private Margins margins = AppSettings.getInstance().getMargins();
    private RichTextArea edited;
    private Runnable onRoomChanged = () -> {
    };

    public MarginTexts(Pane pane, RichTextArea body) {
        this.pane = pane;
        this.body = body;
        for (RichTextArea area : new RichTextArea[] { header, footer }) {
            area.setWrapText(true);
            area.setManaged(false);
            area.setMouseTransparent(true);
            area.setFocusTraversable(false);
            area.setVisible(false);
            area.getStyleClass().add("margin-text");
            area.totalHeightEstimateProperty().addListener((obs, o, n) -> place.schedule());
        }
        border.getStyleClass().add("margin-text-border");
        hint.getStyleClass().add("margin-text-hint");
        for (Node n : new Node[] { border, hint }) {
            n.setManaged(false);
            n.setMouseTransparent(true);
            n.setVisible(false);
            n.getProperties().put("noExport", Boolean.TRUE);
        }
        pane.getChildren().addAll(header, footer, border, hint);
        pane.widthProperty().addListener((obs, o, n) -> place.schedule());
        pane.heightProperty().addListener((obs, o, n) -> place.schedule());
        AppSettings.getInstance().showPageNumbersProperty().addListener(new WeakChangeListener<>(numbersListener));
    }

    public RichTextArea area(boolean top) {
        return top ? header : footer;
    }

    public void setOnRoomChanged(Runnable action) {
        onRoomChanged = action;
    }

    public void setMargins(Margins margins) {
        this.margins = margins;
        place();
    }

    public void show(boolean top, boolean visible) {
        area(top).setVisible(visible || edited == area(top));
        place();
    }

    public boolean isTop(double y) {
        return y < body.getPadding().getTop();
    }

    public boolean isBottom(double y) {
        return y > pane.getHeight() - body.getPadding().getBottom();
    }

    public void edit(boolean top) {
        stopEditing();
        edited = area(top);
        edited.setMouseTransparent(false);
        edited.setVisible(true);
        edited.toFront();
        body.setOpacity(0.45);
        hint.setText(I18n.t(top ? "margin.editingHeader" : "margin.editingFooter"));
        border.setVisible(true);
        hint.setVisible(true);
        place();
        border.toFront();
        hint.toFront();
        edited.requestFocus();
    }

    public void stopEditing() {
        if (edited == null)
            return;
        edited.setMouseTransparent(true);
        edited.deselect();
        edited = null;
        body.setOpacity(1);
        border.setVisible(false);
        hint.setVisible(false);
    }

    public boolean isEditing() {
        return edited != null;
    }

    private static double height(RichTextArea area) {
        Double estimate = area.totalHeightEstimateProperty().getValue();
        return Math.max(15, estimate == null || estimate.isNaN() ? 0 : estimate);
    }

    private void place() {
        double w = pane.getPrefWidth(), h = pane.getPrefHeight();
        double left = AppSettings.cmToPx(margins.left()), right = AppSettings.cmToPx(margins.right());
        double top = AppSettings.cmToPx(margins.top()), bottom = AppSettings.cmToPx(margins.bottom());
        double textWidth = Math.max(50, w - left - right);

        double headerHeight = height(header), footerHeight = height(footer);
        double headerY = Math.clamp((top - headerHeight) / 2, EDGE, FAR_EDGE);
        double under = AppSettings.getInstance().isShowPageNumbers() ? NUMBER_SPACE
                : Math.clamp((bottom - footerHeight) / 2, EDGE, FAR_EDGE);
        header.resizeRelocate(left, headerY, textWidth, headerHeight);
        footer.resizeRelocate(left, h - under - footerHeight, textWidth, footerHeight);

        double roomTop = header.isVisible() ? Math.max(top, headerY + headerHeight + GAP) : top;
        double roomBottom = footer.isVisible() ? Math.max(bottom, under + footerHeight + GAP) : bottom;
        if (edited != null) {
            double y = edited == header ? roomTop - GAP / 2 : h - roomBottom + GAP / 2;
            border.setStartX(left);
            border.setEndX(w - right);
            border.setStartY(y);
            border.setEndY(y);
            hint.applyCss();
            hint.autosize();
            hint.relocate(w - right - hint.getWidth(), edited == header ? y + 4 : y - 4 - hint.getHeight());
        }
        Insets room = new Insets(roomTop, right, roomBottom, left);
        if (!room.equals(body.getPadding())) {
            body.setPadding(room);
            onRoomChanged.run();
        }
    }
}
