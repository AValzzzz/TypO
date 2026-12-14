package com.example.view;

import java.util.List;
import java.util.function.IntConsumer;

import com.example.model.TextStyle;
import com.example.model.Toc;
import com.example.model.i18n.I18n;
import com.example.model.language.maths.MathObject;

import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.text.Text;

public final class TocView extends Region {
    private static final double LEVEL_INDENT = 18;
    private static final double ROW = 1.6;
    private static final double GAP = 6;

    private static IntConsumer onOpen = n -> {
    };

    private final double width, height;

    public static void setOnOpen(IntConsumer action) {
        onOpen = action;
    }

    public TocView(MathObject toc, TextStyle style) {
        List<Toc.Entry> entries = Toc.entries(toc);
        double size = style.shownFontSize() == null ? 12 : style.shownFontSize();
        double row = size * ROW;
        if (Toc.isEmptyTable(toc)) {
            width = Toc.width(toc);
            height = row;
            Text hint = text(I18n.t("toc.empty"), style.withItalic(true).withTextColor(Color.GRAY));
            hint.setLayoutY(row / 2);
            getChildren().add(hint);
        } else {
            width = entries.isEmpty() ? 0 : Toc.width(toc);
            height = entries.size() * row;
            for (int i = 0; i < entries.size(); i++)
                addRow(entries.get(i), i * row, row, style);
        }
        setMinSize(width, height);
        setPrefSize(width, height);
        setMaxSize(width, height);
    }

    @Override
    public double getBaselineOffset() {
        return height;
    }

    private static Text text(String s, TextStyle style) {
        Text t = new Text(s);
        t.setTextOrigin(VPos.CENTER);
        t.setStyle(style.withLink(null).withUnderline(false).toCss());
        return t;
    }

    private void addRow(Toc.Entry entry, double y, double rowHeight, TextStyle style) {
        TextStyle look = style.withBold(style.bold() || entry.level() == 1);
        double x = (entry.level() - 1) * LEVEL_INDENT;
        Text page = text(String.valueOf(entry.page()), look);
        Text title = text(entry.title(), look);
        Line dots = new Line();
        dots.setStroke(style.textColor() == null ? Color.GRAY : style.textColor());
        dots.getStrokeDashArray().setAll(1.0, 4.0);
        dots.setStrokeWidth(1);
        getChildren().addAll(title, dots, page);

        Runnable place = () -> {
            double pageX = width - page.getLayoutBounds().getWidth();
            title.setLayoutX(x);
            title.setLayoutY(y + rowHeight / 2);
            shorten(title, entry.title(), pageX - x - 4 * GAP);
            page.setLayoutX(pageX);
            page.setLayoutY(y + rowHeight / 2);
            double from = x + title.getLayoutBounds().getWidth() + GAP, to = pageX - GAP;
            dots.setVisible(to > from);
            dots.setStartX(from);
            dots.setEndX(Math.max(from, to));
            double baseline = y + rowHeight / 2 + title.getFont().getSize() * 0.32;
            dots.setStartY(baseline);
            dots.setEndY(baseline);
        };
        title.fontProperty().addListener(o -> place.run());
        page.fontProperty().addListener(o -> place.run());
        place.run();

        Region target = new Region();
        target.resizeRelocate(0, y, width, rowHeight);
        target.setManaged(false);
        target.getProperties().put("noExport", Boolean.TRUE);
        target.setCursor(Cursor.HAND);
        target.getStyleClass().add("toc-row");
        target.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                onOpen.accept(entry.number());
                e.consume();
            }
        });
        getChildren().add(target);
    }

    private static void shorten(Text text, String full, double available) {
        text.setText(full);
        String s = full;
        while (s.length() > 1 && text.getLayoutBounds().getWidth() > available) {
            s = s.substring(0, s.length() - 1);
            text.setText(s.stripTrailing() + "\u2026");
        }
    }
}
