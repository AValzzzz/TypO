package com.example.view;

import com.example.model.i18n.I18n;

import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public final class FindBar extends VBox {
    public interface Actions {
        void search(String text, boolean matchCase);

        void go(int step);

        void replace(String replacement);

        void replaceAll(String replacement);

        void close();
    }

    private static final PseudoClass NOTHING = PseudoClass.getPseudoClass("nothing-found");
    private static final double NARROW = 820;

    private final Actions actions;
    private final TextField query = new TextField();
    private final TextField replacement = new TextField();
    private final Label count = new Label();
    private final ToggleButton matchCase = new ToggleButton("Aa");
    private final Button expand = button(Icons.RIGHT, "find.showReplace");
    private final Button previous = button(Icons.UP, "find.previous");
    private final Button next = button(Icons.DOWN, "find.next");
    private final Button replaceOne = new Button(I18n.t("find.replace"));
    private final Button replaceAll = new Button(I18n.t("find.replaceAll"));
    private final HBox replaceRow;

    public FindBar(Actions actions) {
        this.actions = actions;
        getStyleClass().addAll("toolbar", "find-bar");

        query.setPromptText(I18n.t("find.prompt"));
        replacement.setPromptText(I18n.t("find.replacement"));
        count.getStyleClass().add("find-count");
        count.setMinWidth(Region.USE_PREF_SIZE);
        matchCase.setTooltip(new Tooltip(I18n.t("find.matchCase")));
        Button close = button(Icons.CLOSE, "find.close");

        HBox findRow = new HBox(expand, query, count, previous, next, matchCase, close);
        Region indent = new Region();
        indent.minWidthProperty().bind(expand.widthProperty());
        replaceRow = new HBox(indent, replacement, replaceOne, replaceAll);
        for (HBox row : new HBox[] { findRow, replaceRow }) {
            row.setAlignment(Pos.CENTER_LEFT);
            row.setSpacing(4);
        }
        getChildren().addAll(findRow, replaceRow);
        showReplace(false);

        query.textProperty().addListener((obs, o, n) -> search());
        matchCase.selectedProperty().addListener((obs, o, n) -> search());
        expand.setOnAction(e -> {
            showReplace(!replaceRow.isVisible());
            (replaceRow.isVisible() ? replacement : query).requestFocus();
        });
        previous.setOnAction(e -> actions.go(-1));
        next.setOnAction(e -> actions.go(1));
        close.setOnAction(e -> actions.close());
        replaceOne.setOnAction(e -> actions.replace(replacement.getText()));
        replaceAll.setOnAction(e -> actions.replaceAll(replacement.getText()));
        for (Node n : new Node[] { expand, previous, next, matchCase, close, replaceOne, replaceAll })
            n.setFocusTraversable(false);
        addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        setVisible(false);
        setManaged(false);
    }

    public void install(AnchorPane root) {
        root.getChildren().add(this);
        AnchorPane.setRightAnchor(this, 30.0);
        AnchorPane.setTopAnchor(this, 15.0);
        root.widthProperty().addListener((obs, o, width) -> AnchorPane.setTopAnchor(this,
                width.doubleValue() < NARROW ? 76.0 : 15.0));
    }

    private static Button button(String icon, String text) {
        Button b = new Button();
        b.setGraphic(Icons.of(icon));
        b.setTooltip(new Tooltip(I18n.t(text)));
        b.setAccessibleText(I18n.t(text));
        return b;
    }

    private void onKey(KeyEvent e) {
        if (e.getCode() == KeyCode.ESCAPE) {
            actions.close();
        } else if (e.getCode() == KeyCode.ENTER) {
            if (replacement.isFocused())
                actions.replace(replacement.getText());
            else
                actions.go(e.isShiftDown() ? -1 : 1);
        } else if (e.getCode() == KeyCode.TAB && replaceRow.isVisible()) {
            (query.isFocused() ? replacement : query).requestFocus();
        } else {
            return;
        }
        e.consume();
    }

    public void open(String selected, boolean withReplace) {
        if (withReplace)
            showReplace(true);
        boolean opening = !isVisible();
        setVisible(true);
        setManaged(true);
        toFront();
        if (opening)
            Motion.fadeSlideIn(this, -10, 0);
        if (!selected.isEmpty())
            query.setText(selected);
        query.requestFocus();
        query.selectAll();
        search();
    }

    public void hide() {
        setVisible(false);
        setManaged(false);
    }

    private void showReplace(boolean show) {
        replaceRow.setVisible(show);
        replaceRow.setManaged(show);
        expand.setGraphic(Icons.of(show ? Icons.DOWN : Icons.RIGHT));
    }

    private void search() {
        if (isVisible())
            actions.search(query.getText(), matchCase.isSelected());
    }

    public void showCount(int current, int total) {
        boolean searching = !query.getText().isEmpty();
        count.setText(!searching ? "" : total == 0 ? I18n.t("find.none") : current + " / " + total);
        query.pseudoClassStateChanged(NOTHING, searching && total == 0);
        for (Node n : new Node[] { previous, next, replaceOne, replaceAll })
            n.setDisable(total == 0);
    }
}
