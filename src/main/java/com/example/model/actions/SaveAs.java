package com.example.model.actions;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import com.example.model.Page;
import com.example.model.i18n.I18n;
import com.example.model.io.DocumentExporter;
import com.example.model.io.DocumentSession;
import com.example.view.Toast;

import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.ButtonType;
import javafx.stage.FileChooser;
import javafx.stage.FileChooser.ExtensionFilter;
import javafx.stage.Window;

public class SaveAs implements AppAction {

    private final List<Page> pages;
    private final Window owner;
    private final DocumentSession session;

    public SaveAs(List<Page> pages, Window owner, DocumentSession session) {
        this.pages = pages;
        this.owner = owner;
        this.session = session;
    }

    @Override
    public void execute() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("file.saveAs.title"));
        ExtensionFilter docxFilter = new ExtensionFilter(I18n.t("file.filter.docx"), "*.docx");
        ExtensionFilter pdfFilter = new ExtensionFilter(I18n.t("file.filter.pdf"), "*.pdf");
        chooser.getExtensionFilters().addAll(docxFilter, pdfFilter);
        chooser.setSelectedExtensionFilter(docxFilter);

        Path current = session.getCurrentFile();
        if (current != null) {
            chooser.setInitialFileName(withoutExtension(current.getFileName().toString()));
            File folder = current.toAbsolutePath().getParent().toFile();
            if (folder.isDirectory())
                chooser.setInitialDirectory(folder);
        }

        Path target;
        do {
            File chosen = chooser.showSaveDialog(owner);
            if (chosen == null)
                return;
            target = target(chosen, chooser.getSelectedExtensionFilter() == pdfFilter);
            if (target.equals(chosen.toPath()) || !Files.exists(target) || confirmReplace(target))
                break;
            chooser.setInitialFileName(withoutExtension(target.getFileName().toString()));
        } while (true);

        save(target);
    }

    void save(Path target) {
        try {
            if (target.toString().toLowerCase().endsWith(".pdf")) {
                DocumentExporter.writePdf(pages, target);
                Toast.success(I18n.t("toast.exportedPdf"));
            } else {
                DocumentExporter.writeDocx(pages, target);
                session.setCurrentFile(target);
                session.markSaved(DocumentExporter.snapshot(pages));
                Toast.success(I18n.t("toast.saved"));
            }
        } catch (IOException e) {
            new Alert(AlertType.ERROR, I18n.t("file.error.save", e.getMessage())).showAndWait();
        }
    }

    private boolean confirmReplace(Path target) {
        Alert alert = new Alert(AlertType.CONFIRMATION, I18n.t("dialog.replace.content"));
        alert.setTitle(I18n.t("file.saveAs.title"));
        alert.setHeaderText(I18n.t("dialog.replace.header", target.getFileName()));
        alert.initOwner(owner);
        return alert.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }

    static Path target(File chosen, boolean wantsPdf) {
        String name = chosen.getName();
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".pdf") || lower.endsWith(".docx") && !wantsPdf)
            return chosen.toPath();
        String base = lower.endsWith(".docx") ? withoutExtension(name) : name;
        return chosen.toPath().resolveSibling(base + (wantsPdf ? ".pdf" : ".docx"));
    }

    private static String withoutExtension(String name) {
        return name.replaceFirst("(?i)\\.(docx|pdf)$", "");
    }
}
