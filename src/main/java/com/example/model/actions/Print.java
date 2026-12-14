package com.example.model.actions;

import java.awt.print.PrinterException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.example.model.Page;
import com.example.model.i18n.I18n;
import com.example.model.io.DocumentExporter;
import com.example.model.io.DocumentPrinter;
import com.example.view.PrintDialog;
import com.example.view.Toast;

import javafx.stage.Window;
public class Print implements AppAction {
    private final List<Page> pages;
    private final Window owner;
    private final String name;

    public Print(List<Page> pages, Window owner, String name) {
        this.pages = pages;
        this.owner = owner;
        this.name = name;
    }

    @Override
    public void execute() {
        new PrintDialog(owner, pages.size()).showAndWait().ifPresent(this::print);
    }

    private void print(PrintDialog.Choice choice) {
        Path pdf;
        try {
            pdf = Files.createTempFile("typo-print-", ".pdf");
            DocumentExporter.writePdf(pages, pdf);
        } catch (IOException e) {
            Toast.error(I18n.t("print.error", e.getMessage()));
            return;
        }
        Toast.info(I18n.t("print.sending"));
        CompletableFuture.runAsync(() -> {
            try {
                DocumentPrinter.print(pdf, name, choice.printer(), choice.pages(), choice.copies(),
                        choice.twoSided());
                Toast.success(I18n.t("print.sent"));
            } catch (IOException | PrinterException | RuntimeException e) {
                Toast.error(I18n.t("print.error", e.getMessage()));
            } finally {
                pdf.toFile().delete();
            }
        });
    }
}
