package com.example.model.actions;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;

import com.example.model.Page;
import com.example.model.i18n.I18n;
import com.example.view.ImageOverlay;

import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.FileChooser;
import javafx.stage.Window;

public class ImportImage implements AppAction {
    private final Page page;
    private final Window owner;

    public ImportImage(Page page, Window owner) {
        this.page = page;
        this.owner = owner;
    }

    @Override
    public void execute() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(I18n.t("file.import.title"));
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter(I18n.t("file.filter.images"), "*.png", "*.jpg", "*.jpeg", "*.gif",
                        "*.bmp"),
                new FileChooser.ExtensionFilter("PNG", "*.png"),
                new FileChooser.ExtensionFilter("JPEG", "*.jpg", "*.jpeg"));

        File file = chooser.showOpenDialog(owner);
        if (file != null)
            load(file);
    }

    void load(File file) {
        try {
            byte[] bytes = Files.readAllBytes(file.toPath());
            Image image = new Image(new ByteArrayInputStream(bytes));
            if (image.isError() || image.getWidth() <= 0 || image.getHeight() <= 0) {
                showError(I18n.t("file.error.image", file.getName()));
                return;
            }
            place(page, image, bytes, extensionOf(file.getName()), -1);
        } catch (IOException e) {
            showError(I18n.t("file.error.open", e.getMessage()));
        }
    }

    static ImageOverlay place(Page page, Image image, byte[] bytes, String format, double y) {
        double width = Math.min(image.getWidth(), 250);
        double height = width / (image.getWidth() / image.getHeight());
        double room = page.getPane().getHeight() - height;
        return page.addImageOverlay(image, (page.getPane().getWidth() - width) / 2,
                y < 0 ? room / 2 : Math.max(0, Math.min(room, y)), width, height, format,
                Base64.getEncoder().encodeToString(bytes));
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message);
        alert.initOwner(owner);
        alert.showAndWait();
    }

    static String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        String ext = dot >= 0 ? filename.substring(dot + 1).toLowerCase() : "png";
        return ext.equals("jpeg") ? "jpg" : ext;
    }
}