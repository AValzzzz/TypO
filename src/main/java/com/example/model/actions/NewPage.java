package com.example.model.actions;

import com.example.model.Page;
import com.example.view.Motion;
import com.example.view.RichTextArea;

import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;

public class NewPage implements AppAction {
    private static final double PAGE_WIDTH = 595.0;
    private static final double PAGE_HEIGHT = 842.0;

    private final VBox pagesContainer;
    private final int index;
    private Page createdPage;

    public NewPage(VBox pagesContainer) {
        this(pagesContainer, pagesContainer.getChildren().size());
    }

    public NewPage(VBox pagesContainer, int index) {
        this.pagesContainer = pagesContainer;
        this.index = index;
    }

    @Override
    public void execute() {
        Pane pane = new Pane();
        pane.setPrefSize(PAGE_WIDTH, PAGE_HEIGHT);
        pane.setMinSize(PAGE_WIDTH, PAGE_HEIGHT);
        pane.setMaxSize(PAGE_WIDTH, PAGE_HEIGHT);
        pane.setStyle("-fx-background-color: #FFFFFF;");

        RichTextArea editor = new RichTextArea();
        editor.setWrapText(true);
        editor.setPrefSize(PAGE_WIDTH, PAGE_HEIGHT);
        editor.relocate(0, 0);
        pane.getChildren().add(editor);
        pagesContainer.getChildren().add(index, pane);

        this.createdPage = new Page(pane, editor);
        Motion.fadeSlideIn(pane, 36, 0);
    }

    public Page getCreatedPage() {
        return createdPage;
    }
}