package com.example.view;

import java.util.Locale;

import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.io.ColorUtil;
import com.example.model.settings.CodeTheme;

import javafx.beans.InvalidationListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.scene.text.TextFlow;

final class ParagraphLook {
    private static final String KEY = "paragraphLook";
    private static final String FONT = "paragraphLook.font";
    private static final double NORMAL_SPACING = 1;

    private final TextFlow flow;
    private final Text marker = new Text();
    private final InvalidationListener textChanged = obs -> placeMarker();
    private ParagraphStyle style = ParagraphStyle.DEFAULT;
    private double shownSpacing = -1;

    private ParagraphLook(TextFlow flow) {
        this.flow = flow;
        marker.setManaged(false);
        marker.setMouseTransparent(true);
        marker.setTextOrigin(VPos.BASELINE);
        marker.getStyleClass().add("list-marker");
        flow.getChildren().forEach(this::watch);
        flow.getChildren().addListener((ListChangeListener<Node>) c -> {
            boolean texts = false;
            while (c.next()) {
                c.getAddedSubList().forEach(this::watch);
                texts |= c.getAddedSubList().stream().anyMatch(n -> n instanceof Text t && t != marker);
            }
            if (texts)
                space();
        });
        flow.layoutBoundsProperty().addListener(textChanged);
    }

    static void apply(TextFlow flow, ParagraphStyle style) {
        ParagraphStyle s = ParagraphStyle.orDefault(style);
        Object known = flow.getProperties().get(KEY);
        boolean plain = s.list() == null && s.lineSpacing() == 1;
        if (known == null && !plain)
            flow.getProperties().put(KEY, known = new ParagraphLook(flow));

        CodeTheme theme = s.codeTheme();
        if (theme != null) {
            flow.setStyle("-fx-background-color: " + ColorUtil.toCssRgba(theme.getBackground()) + ";"
                    + (s.push() == 0 ? "" : "-fx-background-insets: " + s.push() + " 0 0 0;"));
            flow.setPadding(new Insets(2 + s.push(), 8, 2, 8));
            flow.setMaxWidth(Double.MAX_VALUE);
            flow.setTextAlignment(TextAlignment.LEFT);
        } else {
            flow.setStyle("");
            flow.setPadding(new Insets((s.isRest() ? 0 : s.spaceBefore()) + s.push(), 0, s.spaceAfter(), s.textIndent()));
            flow.setTextAlignment(s.alignment());
        }
        if (known instanceof ParagraphLook look)
            look.show(theme != null ? ParagraphStyle.DEFAULT : s);
    }

    private void watch(Node n) {
        if (n instanceof Text t && t != marker) {
            t.fontProperty().addListener(textChanged);
            t.fillProperty().addListener(textChanged);
        }
    }

    private void show(ParagraphStyle s) {
        style = s;
        boolean visible = s.list() != null && s.marker() != null && !s.marker().isEmpty();
        marker.setText(visible ? s.marker() : "");
        if (visible && marker.getParent() == null)
            flow.getChildren().add(marker);
        else if (!visible)
            flow.getChildren().remove(marker);
        shownSpacing = -1;
        space();
        placeMarker();
    }

    private void space() {
        double height = 0;
        for (Node n : flow.getChildren())
            if (n.getProperties().get(FONT) instanceof Font font)
                height = Math.max(height, lineHeight(font));
        double spacing = style.lineSpacing() == 1 ? 0 : (style.lineSpacing() - 1) * height;
        if (spacing == shownSpacing)
            return;
        shownSpacing = spacing;
        String others = flow.getStyle().replaceAll("-fx-line-spacing:[^;]*;", "");
        flow.setStyle(spacing == 0 ? others
                : others + String.format(Locale.ROOT, "-fx-line-spacing: %.2f;", NORMAL_SPACING + spacing));
    }

    static void announceFont(Node text, TextStyle style) {
        String family = style.codeBlock() || style.fontFamily() == null ? FontCatalog.defaultFamily()
                : style.fontFamily();
        Integer size = style.shownFontSize();
        text.getProperties().put(FONT, Font.font(family, size == null ? 12 : size));
    }

    private void placeMarker() {
        if (marker.getParent() == null)
            return;
        for (Node n : flow.getChildren())
            if (n instanceof Text t && t != marker && t.isManaged()) {
                marker.setFont(t.getFont());
                marker.setFill(t.getFill());
                break;
            }
        marker.setLayoutX(style.textIndent() - ParagraphStyle.MARKER_WIDTH);
        marker.setLayoutY(flow.getBaselineOffset());
    }

    private static double lineHeight(Font font) {
        double[] m = TightTextShapes.metrics(font);
        return m[0] + m[1];
    }
}
