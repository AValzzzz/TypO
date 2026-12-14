package com.example.model.actions;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import com.example.model.Page;
import com.example.model.i18n.I18n;
import com.example.model.io.DocumentExporter;
import com.example.model.io.DocumentSession;
import com.example.view.Toast;

import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.layout.Region;
import javafx.stage.Window;

public class Save implements AppAction {
    private final List<Page> pages;
    private final Window owner;
    private final DocumentSession session;

    public Save(List<Page> pages, Window owner, DocumentSession session) {
        this.pages = pages;
        this.owner = owner;
        this.session = session;
    }

    @Override
    public void execute() {
        Path target = session.getCurrentFile();
        if (target == null) {
            new SaveAs(pages, owner, session).execute();
            return;
        }

        if (!session.getLosses().isEmpty() && !confirmLosses(target))
            return;

        try {
            DocumentExporter.writeDocx(pages, target);
            session.setLosses(List.of());
            session.markSaved(DocumentExporter.snapshot(pages));
            Toast.success(I18n.t("toast.saved"));
        } catch (IOException e) {
            new Alert(AlertType.ERROR, I18n.t("file.error.save", e.getMessage())).showAndWait();
        }
    }

    private boolean confirmLosses(Path target) {
        ButtonType copy = new ButtonType(I18n.t("dialog.losses.copy"), ButtonData.YES);
        ButtonType replace = new ButtonType(I18n.t("dialog.losses.replace"), ButtonData.NO);
        ButtonType cancel = new ButtonType(I18n.t("dialog.unsaved.cancel"), ButtonData.CANCEL_CLOSE);
        StringBuilder list = new StringBuilder();
        for (String key : session.getLosses())
            list.append("\n\u2022 ").append(I18n.t(key));
        Alert alert = new Alert(AlertType.WARNING, I18n.t("dialog.losses.content") + "\n" + list, copy, replace, cancel);
        alert.setTitle(I18n.t("dialog.losses.title"));
        alert.setHeaderText(I18n.t("dialog.losses.header", target.getFileName()));
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        alert.getDialogPane().setPrefWidth(520);
        for (ButtonType type : alert.getButtonTypes()) {
            Button button = (Button) alert.getDialogPane().lookupButton(type);
            ButtonBar.setButtonUniformSize(button, false);
            button.setMinWidth(Region.USE_PREF_SIZE);
        }
        alert.initOwner(owner);
        ButtonType choice = alert.showAndWait().orElse(cancel);
        if (choice == copy)
            new SaveAs(pages, owner, session).execute();
        return choice == replace;
    }
}
