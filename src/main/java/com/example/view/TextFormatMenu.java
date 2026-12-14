package com.example.view;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.UnaryOperator;

import com.example.model.ParagraphStyle;
import com.example.model.ParagraphStyle.ListKind;
import com.example.model.TextStyle;
import com.example.model.i18n.I18n;

import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Pos;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.CustomMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;

public class TextFormatMenu extends ContextMenu {
    private static final double[] LINE_SPACINGS = { 1, 1.15, 1.5, 2 };
    private static final double[] SPACES_AFTER = { 0, 6, 12 };
    private static final int[] SIZES = { 8, 10, 12, 14, 18, 24, 36, 48, 72 };

    private ContextMenu host = this;
    private final RichTextArea editor;
    private final Consumer<UnaryOperator<TextStyle>> onChange;
    private final Consumer<UnaryOperator<ParagraphStyle>> onParagraphs;
    private final IntConsumer onHeading;

    public TextFormatMenu(RichTextArea editor, Consumer<UnaryOperator<TextStyle>> onChange,
            Consumer<UnaryOperator<ParagraphStyle>> onParagraphs, IntConsumer onHeading) {
        this.editor = editor;
        this.onChange = onChange;
        this.onParagraphs = onParagraphs;
        this.onHeading = onHeading;

        if (onHeading != null)
            getItems().add(headingMenu());
        getItems().addAll(
                listMenu(),
                new SeparatorMenuItem(),
                fontItem(),
                sizeMenu(),
                colorItem(),
                new SeparatorMenuItem(),
                toggleItem(I18n.t("fmt.bold"), TextStyle::bold, TextStyle::withBold),
                toggleItem(I18n.t("fmt.italic"), TextStyle::italic, TextStyle::withItalic),
                toggleItem(I18n.t("fmt.strike"), TextStyle::strikethrough, TextStyle::withStrikethrough),
                underlineToggle(),
                underlineStyleToggle(),
                underlineColorItem(),
                highlightToggle(),
                highlightColorItem(),
                new SeparatorMenuItem(),
                alignmentMenu(),
                spacingMenu());
    }

    public static Menu submenu(ContextMenu host, RichTextArea editor, Consumer<UnaryOperator<TextStyle>> onChange,
            Consumer<UnaryOperator<ParagraphStyle>> onParagraphs, IntConsumer onHeading) {
        TextFormatMenu format = new TextFormatMenu(editor, onChange, onParagraphs, onHeading);
        format.host = host;
        Menu menu = new Menu(I18n.t("fmt.menu"));
        List<MenuItem> items = List.copyOf(format.getItems());
        format.getItems().clear();
        menu.getItems().addAll(items);
        return menu;
    }

    public static Menu submenu(ContextMenu host, RichTextArea editor) {
        return submenu(host, editor, editor::updateSelectionStyle, editor::updateSelectionParagraphStyle, null);
    }

    public static TextFormatMenu ofObject(RichTextArea editor) {
        return new TextFormatMenu(editor, editor::updateSelectionStyle, editor::updateSelectionParagraphStyle, null);
    }

    private Menu sizeMenu() {
        Menu menu = new Menu(I18n.t("fmt.size"));
        Integer current = editor.commonValue(TextStyle::fontSize).orElse(null);
        ToggleGroup group = new ToggleGroup();

        for (int size : SIZES) {
            RadioMenuItem item = new RadioMenuItem(String.valueOf(size));
            item.setToggleGroup(group);
            item.setSelected(current != null && current == size);
            item.setOnAction(e -> onChange.accept(s -> s.withFontSize(size)));
            menu.getItems().add(item);
        }

        TextField field = new TextField(current != null ? String.valueOf(current) : "");
        field.setPromptText(I18n.t("fmt.sizePrompt"));
        field.setPrefColumnCount(4);
        field.setOnAction(e -> {
            try {
                int size = Integer.parseInt(field.getText().trim());
                if (size < 1 || size > 400) {
                    throw new NumberFormatException();
                }
                onChange.accept(s -> s.withFontSize(size));
                host.hide();
            } catch (NumberFormatException ex) {
                field.setStyle("-fx-border-color: red");
            }
        });

        HBox custom = new HBox(6, new Label(I18n.t("fmt.otherSize")), field);
        custom.setAlignment(Pos.CENTER_LEFT);

        menu.getItems().addAll(new SeparatorMenuItem(), new CustomMenuItem(custom, false));
        return menu;
    }

    private MenuItem colorItem() {
        ColorPicker picker = new ColorPicker(editor.commonValue(TextStyle::textColor).orElse(Color.BLACK));
        picker.setOnAction(e -> {
            Color color = picker.getValue();
            onChange.accept(s -> s.withTextColor(color));
            host.hide();
        });

        return colorRow(I18n.t("fmt.color"), picker);
    }

    private void keepMenuOpenWhilePickerActive(ColorPicker picker) {
        picker.showingProperty().addListener((obs, wasShowing, isShowing) -> {
            if (isShowing) {
                host.setAutoHide(false);
            } else {
                host.setAutoHide(true);
            }
        });
    }

    private MenuItem underlineStyleToggle() {
        return toggleItem(I18n.t("fmt.underlineDotted"), TextStyle::underlineDotted, TextStyle::withUnderlineDotted);
    }

    private MenuItem toggleItem(String label, Function<TextStyle, Boolean> getter,
            BiFunction<TextStyle, Boolean, TextStyle> setter) {
        CheckMenuItem item = new CheckMenuItem(label);
        item.setSelected(editor.commonValue(getter).orElse(false));
        item.setOnAction(e -> {
            boolean enabled = item.isSelected();
            onChange.accept(s -> setter.apply(s, enabled));
        });
        return item;
    }

    private MenuItem underlineToggle() {
        return toggleItem(I18n.t("fmt.underline"), TextStyle::underline, TextStyle::withUnderline);
    }

    private MenuItem underlineColorItem() {
        Color current = editor.commonValue(TextStyle::underlineColor).orElse(Color.BLACK);
        ColorPicker picker = new ColorPicker(current);
        picker.setOnAction(e -> {
            Color color = picker.getValue();
            onChange.accept(s -> s.withUnderline(true).withUnderlineColor(color));
            host.hide();
        });
        return colorRow(I18n.t("fmt.underlineColor"), picker);
    }

    private MenuItem highlightToggle() {
        CheckMenuItem item = new CheckMenuItem(I18n.t("fmt.highlight"));
        boolean active = editor.commonValue(TextStyle::highlight).isPresent();
        item.setSelected(active);
        item.setOnAction(e -> onChange.accept(s -> s.withHighlight(item.isSelected() ? Color.YELLOW : null)));
        return item;
    }

    private MenuItem highlightColorItem() {
        Color current = editor.commonValue(TextStyle::highlight).orElse(Color.YELLOW);
        ColorPicker picker = new ColorPicker(current);
        picker.setOnAction(e -> {
            Color color = picker.getValue();
            onChange.accept(s -> s.withHighlight(color));
            host.hide();
        });
        return colorRow(I18n.t("fmt.highlightColor"), picker);
    }

    private MenuItem colorRow(String label, ColorPicker picker) {
        keepMenuOpenWhilePickerActive(picker);
        HBox row = new HBox(8, new Label(label), picker);
        row.setAlignment(Pos.CENTER_LEFT);
        return new CustomMenuItem(row, false);
    }

    private Menu headingMenu() {
        Menu menu = new Menu(I18n.t("fmt.heading"));
        Integer current = editor.commonParagraphValue(ParagraphStyle::heading).orElse(-1);
        ToggleGroup group = new ToggleGroup();
        for (int h = 1; h <= 3; h++)
            menu.getItems().add(choice(I18n.t("fmt.heading" + h), current, h, group, onHeading::accept));
        menu.getItems().add(choice(I18n.t("fmt.heading0"), current, 0, group, onHeading::accept));
        return menu;
    }

    private Menu listMenu() {
        Menu menu = new Menu(I18n.t("fmt.list"));
        Optional<Optional<ListKind>> common = editor.commonParagraphValue(s -> Optional.ofNullable(s.list()));
        Object current = common.isEmpty() ? "mixed" : common.get().orElse(null);
        ToggleGroup group = new ToggleGroup();
        menu.getItems().addAll(
                choice(I18n.t("fmt.listBullets"), current, ListKind.BULLET, group, k -> setList((ListKind) k)),
                choice(I18n.t("fmt.listNumbers"), current, ListKind.NUMBER, group, k -> setList((ListKind) k)),
                choice(I18n.t("fmt.listNone"), current, null, group, k -> setList(null)),
                new SeparatorMenuItem(),
                action(I18n.t("fmt.listDeeper"), () -> onParagraphs.accept(s -> s.shifted(1))),
                action(I18n.t("fmt.listHigher"), () -> onParagraphs.accept(s -> s.shifted(-1))));
        if (current == ListKind.NUMBER) {
            List<ParagraphStyle> selected = editor.selectedParagraphStyles();
            CheckMenuItem resume = new CheckMenuItem(I18n.t("fmt.listContinue"));
            resume.setSelected(selected.get(0).start() == ParagraphStyle.CONTINUE);
            resume.setOnAction(e -> {
                boolean[] first = { true };
                onParagraphs.accept(s -> {
                    ParagraphStyle changed = first[0]
                            ? s.withStart(resume.isSelected() ? ParagraphStyle.CONTINUE : 0) : s;
                    first[0] = false;
                    return changed;
                });
            });
            menu.getItems().add(resume);
        }
        return menu;
    }

    private void setList(ListKind kind) {
        onParagraphs.accept(s -> s.withList(kind, s.level(), 0));
    }

    private Menu spacingMenu() {
        Menu menu = new Menu(I18n.t("fmt.spacing"));
        Double lines = editor.commonParagraphValue(ParagraphStyle::lineSpacing).orElse(-1.0);
        ToggleGroup lineGroup = new ToggleGroup();
        for (double v : LINE_SPACINGS)
            menu.getItems().add(choice(I18n.t("fmt.lines", NumberFormat.getInstance().format(v)), lines, v, lineGroup,
                    x -> onParagraphs.accept(s -> s.withLineSpacing(x))));
        menu.getItems().add(new SeparatorMenuItem());
        Double after = editor.commonParagraphValue(ParagraphStyle::spaceAfter).orElse(-1.0);
        ToggleGroup afterGroup = new ToggleGroup();
        for (int i = 0; i < SPACES_AFTER.length; i++)
            menu.getItems().add(choice(I18n.t("fmt.after" + i), after, SPACES_AFTER[i], afterGroup,
                    x -> onParagraphs.accept(s -> s.withSpaceAfter(x))));
        menu.getItems().addAll(new SeparatorMenuItem(),
                action(I18n.t("fmt.indentMore"), () -> onParagraphs.accept(s -> s.shifted(1))),
                action(I18n.t("fmt.indentLess"), () -> onParagraphs.accept(s -> s.shifted(-1))));
        return menu;
    }

    private static MenuItem action(String label, Runnable action) {
        MenuItem item = new MenuItem(label);
        item.setOnAction(e -> action.run());
        return item;
    }

    private static <T> RadioMenuItem choice(String label, Object current, T value, ToggleGroup group,
            Consumer<T> onChoose) {
        RadioMenuItem item = new RadioMenuItem(label);
        item.setToggleGroup(group);
        item.setSelected(Objects.equals(current, value));
        item.setOnAction(e -> onChoose.accept(value));
        return item;
    }

    private Menu alignmentMenu() {
        Menu menu = new Menu(I18n.t("fmt.align"));

        boolean hasEditableParagraph = editor.selectedParagraphStyles().stream().anyMatch(s -> !s.codeBlock());
        menu.setDisable(!hasEditableParagraph);

        TextAlignment current = editor.commonParagraphValue(ParagraphStyle::alignment).orElse(null);
        ToggleGroup group = new ToggleGroup();

        menu.getItems().addAll(
                alignmentItem(I18n.t("fmt.alignLeft"), TextAlignment.LEFT, current, group),
                alignmentItem(I18n.t("fmt.alignCenter"), TextAlignment.CENTER, current, group),
                alignmentItem(I18n.t("fmt.alignRight"), TextAlignment.RIGHT, current, group),
                alignmentItem(I18n.t("fmt.alignJustify"), TextAlignment.JUSTIFY, current, group));
        return menu;
    }

    private RadioMenuItem alignmentItem(String label, TextAlignment value, TextAlignment current, ToggleGroup group) {
        RadioMenuItem item = new RadioMenuItem(label);
        item.setToggleGroup(group);
        item.setSelected(value == current);
        item.setOnAction(e -> onParagraphs.accept(s -> s.withAlignment(value)));
        return item;
    }

    private MenuItem fontItem() {
        Optional<Optional<String>> common = editor.commonValue(s -> Optional.ofNullable(s.fontFamily()));
        String current = common.flatMap(o -> o).orElse(null);
        boolean mixed = common.isEmpty();
        String initialText = current == null ? "" : current;

        List<String> fonts = FontCatalog.available();
        FilteredList<String> filtered = new FilteredList<>(FXCollections.observableArrayList(fonts), f -> true);

        ComboBox<String> combo = new ComboBox<>(filtered);
        combo.setEditable(true);
        combo.setPrefWidth(210);
        combo.setVisibleRowCount(10);
        combo.setPromptText(I18n.t(mixed ? "fmt.fontMixed" : "fmt.fontDefault"));
        combo.getEditor().setText(initialText);

        combo.setCellFactory(lv -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setFont(Font.getDefault());
                } else {
                    setText(item);
                    setFont(Font.font(item, 14));
                }
            }
        });

        combo.getEditor().textProperty().addListener((obs, old, text) -> {
            combo.getEditor().setStyle("");
            if (text != null && text.equals(combo.getValue()))
                return; 
            String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
            filtered.setPredicate(f -> q.isEmpty() || f.toLowerCase(Locale.ROOT).contains(q));
            if (filtered.isEmpty())
                combo.hide();
            else if (!combo.isShowing() && combo.getEditor().isFocused())
                combo.show();
        });

        combo.setOnAction(e -> {
            String picked = combo.getValue();
            if (picked == null)
                picked = combo.getEditor().getText();
            picked = picked == null ? "" : picked.trim();

            if (picked.equals(initialText))
                return;

            if (picked.isEmpty()) {
                applyFont(null); 
                return;
            }
            String match = null;
            for (String f : fonts)
                if (f.equalsIgnoreCase(picked)) {
                    match = f;
                    break;
                }
            if (match == null && !filtered.isEmpty())
                match = filtered.get(0);
            if (match == null) {
                combo.getEditor().setStyle("-fx-border-color: red");
                return;
            }
            applyFont(match);
        });

        combo.showingProperty().addListener((obs, was, is) -> host.setAutoHide(!is));

        HBox row = new HBox(8, new Label(I18n.t("fmt.font")), combo);
        row.setAlignment(Pos.CENTER_LEFT);
        return new CustomMenuItem(row, false);
    }

    private void applyFont(String family) {
        onChange.accept(s -> s.codeBlock() ? s : s.withFontFamily(family));
        host.hide();
    }
}