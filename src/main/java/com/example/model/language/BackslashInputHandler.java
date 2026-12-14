package com.example.model.language;

import java.util.Optional;
import java.util.function.Consumer;

import com.example.model.TextStyle;
import com.example.model.language.shapes.ShapeType;
import com.example.view.RichTextArea;

import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;

public class BackslashInputHandler {
    private static RichTextArea commandArea;
    private static int commandStart;

    private record Conversion(int start, String result, String command) {
        int end() {
            return start + result.length();
        }
    }

    private final RichTextArea editor;
    private final CommandRegistry registry;
    private final Consumer<ShapeType> shapeSpawner;
    private final Runnable arrowSpawner;
    private final Runnable tableSpawner, tocSpawner;
    private Conversion converted;

    public BackslashInputHandler(RichTextArea editor, CommandRegistry registry) {
        this(editor, registry, null, null, null, null);
    }

    public BackslashInputHandler(RichTextArea editor, CommandRegistry registry, Consumer<ShapeType> shapeSpawner,
            Runnable arrowSpawner, Runnable tableSpawner, Runnable tocSpawner) {
        this.editor = editor;
        this.registry = registry;
        this.shapeSpawner = shapeSpawner;
        this.arrowSpawner = arrowSpawner;
        this.tableSpawner = tableSpawner;
        this.tocSpawner = tocSpawner;
        editor.addEventFilter(KeyEvent.KEY_TYPED, this::onKeyTyped);
        editor.addEventFilter(KeyEvent.KEY_PRESSED, this::onKeyPressed);
        editor.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> converted = null);
    }

    private void onKeyTyped(KeyEvent event) {
        String character = event.getCharacter();
        if (character == null || character.isEmpty())
            return;
        char c = character.charAt(0);
        if (Character.isISOControl(c)) {
            if (c == '\r' || c == '\n')
                commandArea = null;
            return;
        }

        converted = null;
        if (c == '\\')
            onBackslash(event);
        else if (c == ' ' && commandArea != null && !editor.hasSelection())
            onSpace(event);
    }

    private void onBackslash(KeyEvent event) {
        int caret = editor.getCaretPosition();
        if (!editor.hasSelection() && caret > 0 && commandStart() == caret - 1) {
            event.consume();
            commandArea = null;
            return;
        }
        commandArea = editor;
        commandStart = editor.getSelection().getStart();
    }

    private int commandStart() {
        if (commandArea == null)
            return -1;
        int column = editor.getCaretColumn();
        int found = editor.getParagraph(editor.getCurrentParagraph()).getText().substring(0, column).lastIndexOf('\\');
        if (found < 0)
            return -1;
        int start = editor.getCaretPosition() - column + found;
        boolean stillThere = commandStart < commandArea.getLength()
                && commandArea.getText(commandStart, commandStart + 1).equals("\\");
        return stillThere && (commandArea != editor || commandStart != start) ? -1 : start;
    }

    private void onSpace(KeyEvent event) {
        int start = commandStart();
        if (start < 0)
            return;
        int caret = editor.getCaretPosition();
        String command = editor.getText(start, caret);
        String raw = command.substring(1);
        if (hasOpenParenthesis(raw))
            return;
        commandArea = null;
        if (editor.paragraphStyle(editor.getCurrentParagraph()).codeBlock())
            return;

        Optional<Command> match = registry.find(raw.replaceAll("\\s*([/^_])\\s*", "$1"));
        if (match.isEmpty())
            return;
        CommandResult result = match.get().apply(raw.replaceAll("\\s*([/^_])\\s*", "$1"));
        Runnable spawner = result.isShape() && shapeSpawner != null ? () -> shapeSpawner.accept(result.getShape())
                : result.isArrow() ? arrowSpawner : result.isTable() ? tableSpawner : result.isToc() ? tocSpawner : null;
        if (spawner != null) {
            event.consume();
            editor.replaceText(start, caret, "");
            spawner.run();
        } else if (!result.isShape() && !result.isArrow() && !result.isTable() && !result.isToc()) {
            convert(start, caret, command, result);
        }
    }

    private static boolean hasOpenParenthesis(String raw) {
        int depth = 0;
        for (char c : raw.toCharArray())
            depth += c == '(' ? 1 : c == ')' ? -1 : 0;
        return depth > 0;
    }

    private void convert(int start, int end, String command, CommandResult result) {
        TextStyle style = editor.getStyleOfChar(start);
        if (result.isMathObject()) {
            editor.replaceText(start, end, "");
            editor.insertMathObject(start, result.getMathObject(), style);
        } else {
            editor.replaceText(start, end, result.getText());
            editor.applyStyle(start, start + result.getText().length(), s -> style);
            if (result.hasStyle())
                editor.applyStyle(start + result.getStyleStart(), start + result.getStyleEnd(),
                        result.getStyleChange());
        }
        converted = new Conversion(start, editor.getText(start, editor.getCaretPosition()), command);
    }

    private void onKeyPressed(KeyEvent event) {
        Conversion c = converted;
        if (c == null || event.getCode().isModifierKey())
            return;
        converted = null;
        if (event.getCode() != KeyCode.BACK_SPACE || event.isShortcutDown() || editor.hasSelection())
            return;
        int caret = editor.getCaretPosition();
        if (caret == c.end() + 1 && editor.getText(c.start(), caret).equals(c.result() + " ")) {
            event.consume();
            TextStyle style = editor.getStyleOfChar(c.start());
            editor.replaceText(c.start(), caret, c.command());
            editor.applyStyle(c.start(), c.start() + c.command().length(), s -> style);
            commandArea = editor;
            commandStart = c.start();
        }
    }
}
