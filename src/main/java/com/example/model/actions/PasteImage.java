package com.example.model.actions;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;

import com.example.model.Page;
import com.example.view.ImageOverlay;

import javafx.embed.swing.SwingFXUtils;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.image.Image;
import javafx.scene.input.Clipboard;
import javafx.stage.Window;

public class PasteImage implements AppAction {
    private static final List<String> TYPES = List.of("png", "jpg", "gif", "bmp");

    private final Page page;
    private final Window owner;

    public PasteImage(Page page, Window owner) {
        this.page = page;
        this.owner = owner;
    }

    public static boolean isPossible() {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        return hasImageFiles(clipboard) || clipboard.hasImage() && !clipboard.hasString();
    }

    private static boolean hasImageFiles(Clipboard clipboard) {
        return clipboard.hasFiles() && !clipboard.getFiles().isEmpty() && clipboard.getFiles().stream()
                .allMatch(f -> TYPES.contains(ImportImage.extensionOf(f.getName()).toLowerCase(Locale.ROOT)));
    }

    @Override
    public void execute() {
        Clipboard clipboard = Clipboard.getSystemClipboard();
        if (hasImageFiles(clipboard)) {
            for (File file : clipboard.getFiles())
                new ImportImage(page, owner).load(file);
            return;
        }
        Image image = clipboard.getImage();
        if (image == null || image.getWidth() <= 0)
            return;
        try {
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(SwingFXUtils.fromFXImage(image, null), "png", png);
            ImageOverlay added = ImportImage.place(page, image, png.toByteArray(), "png", underCaret());
            added.setSelected(true);
            added.requestFocus();
        } catch (IOException e) {
            System.err.println("Could not paste the image: " + e.getMessage());
        }
    }

    private double underCaret() {
        Bounds caret = page.getEditor().caretBoundsNow().orElse(null);
        Point2D p = caret == null ? null : page.getPane().screenToLocal(caret.getMinX(), caret.getMaxY());
        return p == null ? -1 : p.getY() + 6;
    }
}
