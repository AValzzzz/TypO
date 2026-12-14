package com.example.view;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import javax.print.PrintService;

import com.example.model.i18n.I18n;
import com.example.model.io.DocumentPrinter;

import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.Window;
import javafx.util.StringConverter;

public final class PrintDialog extends Dialog<PrintDialog.Choice> {
    public record Choice(PrintService printer, List<Integer> pages, int copies, boolean twoSided) {
    }

    private static final String INVALID = "-fx-border-color: red";
    private static final int MAX_COPIES = 999;

    private final int pageCount;
    private final ChoiceBox<PrintService> printer = new ChoiceBox<>();
    private final TextField pages = new TextField();
    private final TextField copies = new TextField("1");
    private final CheckBox twoSided = new CheckBox(I18n.t("print.twoSided"));
    private final Label note = new Label(I18n.t("print.searching"));

    public PrintDialog(Window owner, int pageCount) {
        this.pageCount = pageCount;
        initOwner(owner);
        setTitle(I18n.t("print.title"));
        setHeaderText(I18n.t("print.title"));

        printer.setMaxWidth(Double.MAX_VALUE);
        printer.setConverter(new StringConverter<>() {
            @Override
            public String toString(PrintService p) {
                return p == null ? "" : p.getName();
            }

            @Override
            public PrintService fromString(String s) {
                return null;
            }
        });
        pages.setPromptText(I18n.t("print.allPages"));
        copies.setPrefColumnCount(4);
        copies.setMaxWidth(Region.USE_PREF_SIZE);
        for (TextField field : List.of(pages, copies))
            field.textProperty().addListener((obs, o, n) -> field.setStyle(""));
        note.getStyleClass().add("settings-note");
        note.setWrapText(true);
        note.setPrefWidth(300);
        note.setMinHeight(Region.USE_PREF_SIZE);

        GridPane grid = new GridPane(14, 12);
        grid.setPadding(new Insets(16, 18, 6, 18));
        ColumnConstraints wide = new ColumnConstraints();
        wide.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(new ColumnConstraints(), wide);
        grid.addRow(0, label("print.printer"), printer);
        grid.add(note, 1, 1);
        grid.addRow(2, label("print.pages"), pages);
        grid.addRow(3, label("print.copies"), copies);
        grid.add(twoSided, 1, 4);
        getDialogPane().setContent(grid);
        getDialogPane().setPrefWidth(460);

        ButtonType print = new ButtonType(I18n.t("print.print"), ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(print,
                new ButtonType(I18n.t("dialog.unsaved.cancel"), ButtonData.CANCEL_CLOSE));
        Button printButton = (Button) getDialogPane().lookupButton(print);
        printButton.disableProperty().bind(printer.valueProperty().isNull());
        printButton.addEventFilter(ActionEvent.ACTION, e -> {
            if (choice() == null)
                e.consume();
        });
        setResultConverter(b -> b == print ? choice() : null);
        setOnShown(e -> findPrinters());
    }

    private static Label label(String key) {
        Label l = new Label(I18n.t(key));
        l.setMinWidth(Region.USE_PREF_SIZE);
        l.setAlignment(Pos.CENTER_LEFT);
        GridPane.setValignment(l, VPos.CENTER);
        return l;
    }

    private void findPrinters() {
        CompletableFuture.supplyAsync(DocumentPrinter::printers)
                .whenComplete((found, error) -> Platform.runLater(() -> {
                    boolean none = found == null || found.isEmpty();
                    if (!none) {
                        printer.getItems().setAll(found);
                        printer.setValue(found.get(0));
                    }
                    note.setText(none ? I18n.t("print.none") : "");
                    note.setVisible(none);
                    note.setManaged(none);
                    printer.setDisable(none);
                    if (isShowing())
                        getDialogPane().getScene().getWindow().sizeToScene();
                }));
    }

    private Choice choice() {
        List<Integer> chosen = null;
        int number = 0;
        try {
            chosen = DocumentPrinter.pages(pages.getText(), pageCount);
        } catch (IllegalArgumentException e) {
            pages.setStyle(INVALID);
        }
        try {
            number = Integer.parseInt(copies.getText().trim());
        } catch (NumberFormatException e) {
        }
        if (number < 1 || number > MAX_COPIES)
            copies.setStyle(INVALID);
        return chosen == null || number < 1 || number > MAX_COPIES || printer.getValue() == null ? null
                : new Choice(printer.getValue(), chosen, number, twoSided.isSelected());
    }
}
