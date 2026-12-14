package com.example.model.actions;

import com.example.model.Page;
import com.example.model.i18n.I18n;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

public class DeletePage implements AppAction {
    private final Page page;
    private final Runnable delete;

    public DeletePage(Page page, Runnable delete) {
        this.page = page;
        this.delete = delete;
    }

    @Override
    public void execute() {
        if (page.getText().isBlank() && page.getLayers().isEmpty() || confirm())
            delete.run();
    }

    private boolean confirm() {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.setTitle(I18n.t("dialog.deletePage.title"));
        alert.setHeaderText(I18n.t("dialog.deletePage.header"));
        alert.setContentText(I18n.t("dialog.deletePage.content"));
        if (page.getPane().getScene() != null)
            alert.initOwner(page.getPane().getScene().getWindow());
        return alert.showAndWait().filter(b -> b == ButtonType.OK).isPresent();
    }
}
