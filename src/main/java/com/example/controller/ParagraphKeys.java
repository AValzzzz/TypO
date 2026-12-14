package com.example.controller;

import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.example.model.ParagraphStyle;
import com.example.model.ParagraphStyle.ListKind;
import com.example.model.TextStyle;
import com.example.view.RichTextArea;

import javafx.scene.control.IndexRange;
import javafx.scene.input.KeyEvent;

final class ParagraphKeys {
    private static final Pattern NUMBER = Pattern.compile("(\\d{1,3})[.)]");

    private final RichTextArea editor;
    private final BooleanSupplier startsWithRest;
    private final boolean tabChangesLevel;

    ParagraphKeys(RichTextArea editor, BooleanSupplier startsWithRest, boolean tabChangesLevel) {
        this.editor = editor;
        this.startsWithRest = startsWithRest;
        this.tabChangesLevel = tabChangesLevel;
        editor.addEventFilter(KeyEvent.KEY_TYPED, this::onTyped);
        editor.addEventFilter(KeyEvent.KEY_PRESSED, this::onPressed);
    }

    private ParagraphStyle style() {
        return editor.paragraphStyle(editor.getCurrentParagraph());
    }

    private void onTyped(KeyEvent e) {
        if (!" ".equals(e.getCharacter()) || e.isConsumed() || editor.hasSelection())
            return;
        int paragraph = editor.getCurrentParagraph(), column = editor.getCaretColumn();
        ParagraphStyle s = style();
        if (column == 0 || column > 4 || s.list() != null || s.codeBlock() || s.heading() > 0 || isRest())
            return;
        String before = editor.getParagraph(paragraph).getText().substring(0, column);
        Matcher number = NUMBER.matcher(before);
        ListKind kind = before.equals("-") || before.equals("*") || before.equals("•") ? ListKind.BULLET
                : number.matches() ? ListKind.NUMBER : null;
        if (kind == null)
            return;
        e.consume();
        int at = editor.getCaretPosition();
        editor.insertText(at, " ");
        editor.endUndoStep();
        editor.deleteText(at - column, at + 1);
        int first = kind == ListKind.NUMBER ? Integer.parseInt(number.group(1)) : 0;
        editor.setParagraphStyle(paragraph, s.withList(kind, 0, first > 1 ? first : 0));
        editor.endUndoStep();
    }

    private boolean isRest() {
        return editor.getCurrentParagraph() == 0 && startsWithRest.getAsBoolean();
    }

    private void onPressed(KeyEvent e) {
        if (e.isConsumed() || e.isAltDown() || e.isShortcutDown() || editor.isSpanning())
            return;
        boolean done = switch (e.getCode()) {
            case ENTER -> !e.isShiftDown() && onEnter();
            case TAB -> tabChangesLevel && onTab(e.isShiftDown() ? -1 : 1);
            case BACK_SPACE -> onBackspace();
            default -> false;
        };
        if (done)
            e.consume();
    }

    private boolean onEnter() {
        if (editor.hasSelection())
            return false;
        int paragraph = editor.getCurrentParagraph();
        ParagraphStyle s = style();
        if (s.codeBlock())
            return false;
        if (s.list() != null && editor.getParagraphLength(paragraph) == 0 && !isRest()) {
            editor.setParagraphStyle(paragraph, s.level() > 0 ? s.shifted(-1) : s.withList(null, 0, 0));
            return true;
        }
        boolean atEnd = editor.getCaretColumn() == editor.getParagraphLength(paragraph);
        if (s.heading() > 0 && atEnd) {
            editor.insertPlainParagraph();
            return true;
        }
        if (s.start() != 0) {
            editor.replaceSelection("\n");
            editor.setParagraphStyle(paragraph + 1, editor.paragraphStyle(paragraph + 1).withStart(0));
            return true;
        }
        return false;
    }

    private boolean onTab(int steps) {
        IndexRange sel = editor.getSelection();
        ParagraphStyle s = style();
        boolean several = editor.getSelectedText().contains("\n");
        boolean atStart = sel.getLength() == 0 && editor.getCaretColumn() == 0 && !isRest();
        if (s.codeBlock() || s.list() == null && !several || !several && steps > 0 && !atStart)
            return false;
        editor.updateSelectionParagraphStyle(p -> p.shifted(steps));
        return true;
    }

    private boolean onBackspace() {
        if (editor.hasSelection() || editor.getCaretColumn() > 0 || isRest())
            return false;
        ParagraphStyle s = style();
        if (s.codeBlock() || s.list() == null && s.indent() == 0)
            return false;
        editor.setParagraphStyle(editor.getCurrentParagraph(),
                s.list() != null ? s.withList(null, 0, 0) : s.shifted(-1));
        return true;
    }

    static TextStyle headingText(TextStyle s, int heading) {
        return s.withFontSize(ParagraphStyle.headingSize(heading)).withBold(heading > 0);
    }
}
