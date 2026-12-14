package com.example.model;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import org.fxmisc.richtext.model.StyleSpan;

import com.example.model.TextStyle.CodeLook;
import com.example.model.code.run.CodeBlocks;
import com.example.model.code.run.CodeBlocks.Block;
import com.example.model.code.run.CodeBlocks.Line;
import com.example.model.code.run.CodeBlocks.Part;
import com.example.model.code.syntax.Languages;
import com.example.model.code.syntax.SyntaxHighlighter;
import com.example.model.code.syntax.TokenType;
import com.example.model.settings.AppSettings;
import com.example.model.settings.CodeTheme;
import com.example.view.CoalescedTask;
import com.example.view.RichTextArea;

import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.input.KeyEvent;
import javafx.scene.paint.Color;

public class CodeBlockStyler {
    private static final String CODE_CARET_CLASS = "code-caret-active";

    private final Page page;
    private final Function<Page, List<Page>> chain;
    private final RichTextArea editor;
    private final CoalescedTask rescan = new CoalescedTask(this::rescan);
    private final ChangeListener<CodeTheme> themeListener = (obs, o, n) -> {
        refreshCaretStylesheet();
        rescan.schedule();
    };
    private boolean updating = false;
    private String injectedStylesheet;

    public CodeBlockStyler(Page page, Function<Page, List<Page>> chain) {
        this.page = page;
        this.chain = chain;
        this.editor = page.getEditor();

        editor.addEventFilter(KeyEvent.KEY_TYPED, e -> rescan.schedule());
        editor.addEventFilter(KeyEvent.KEY_PRESSED, e -> rescan.schedule());
        editor.caretPositionProperty().addListener((obs, o, n) -> rescan.schedule());
        editor.plainTextChanges().subscribe(c -> rescan.schedule());

        refreshCaretStylesheet();
        AppSettings.getInstance().codeThemeProperty().addListener(new WeakChangeListener<>(themeListener));
    }

    private void refreshCaretStylesheet() {
        if (injectedStylesheet != null)
            editor.getStylesheets().remove(injectedStylesheet);
        CodeTheme theme = AppSettings.getInstance().codeThemeProperty().get();
        String hex = String.format("#%02X%02X%02X",
                (int) Math.round(theme.getCaretColor().getRed() * 255),
                (int) Math.round(theme.getCaretColor().getGreen() * 255),
                (int) Math.round(theme.getCaretColor().getBlue() * 255));
        String css = "." + CODE_CARET_CLASS + " .caret { -fx-stroke: " + hex + "; }";
        String base64 = Base64.getEncoder().encodeToString(css.getBytes(StandardCharsets.UTF_8));
        injectedStylesheet = "data:text/css;base64," + base64;
        editor.getStylesheets().add(injectedStylesheet);
    }

    public void rescan() {
        if (updating)
            return;
        updating = true;
        try {
            RichTextArea.runDerived(this::restyleChain);
        } finally {
            updating = false;
        }
    }

    private void restyleChain() {
        List<Page> pages = chain.apply(page);
        List<Line> lines = CodeBlocks.lines(pages);
        int caretLine = -1;
        for (Page p : pages) {
            RichTextArea e = p.getEditor();
            if (e.getScene() != null && e.getScene().getFocusOwner() == e)
                caretLine = CodeBlocks.indexOf(lines, p, e.getCurrentParagraph());
        }

        int done = 0;
        boolean caretInCode = false;
        for (Block block : CodeBlocks.find(lines)) {
            for (int k = done; k < block.open(); k++)
                lines.get(k).parts().forEach(CodeBlockStyler::clearLine);
            boolean caretInside = block.contains(caretLine);
            caretInCode |= caretInside;
            styleFence(lines.get(block.open()), caretInside);
            styleFence(lines.get(block.close()), caretInside);
            styleBody(lines, block);
            done = block.close() + 1;
        }
        for (int k = done; k < lines.size(); k++)
            lines.get(k).parts().forEach(CodeBlockStyler::clearLine);
        for (Page p : pages)
            updateCaretColor(p.getEditor(), caretInCode);
    }

    private static void updateCaretColor(RichTextArea editor, boolean insideCode) {
        if (!insideCode)
            editor.getStyleClass().remove(CODE_CARET_CLASS);
        else if (!editor.getStyleClass().contains(CODE_CARET_CLASS))
            editor.getStyleClass().add(CODE_CARET_CLASS);
    }

    private static void restyle(Part p, UnaryOperator<TextStyle> change) {
        if (p.length() > 0)
            p.editor().restyle(p.offset(), p.length(), i -> null, (old, key) -> change.apply(old));
    }

    private static boolean isStyledAsCode(Part p) {
        if (ParagraphStyle.orDefault(p.content().getParagraphStyle()).codeBlock())
            return true;
        for (StyleSpan<TextStyle> span : p.content().getStyleSpans())
            if (span.getStyle().codeTheme() != null || span.getStyle().codeLook() != null)
                return true;
        return false;
    }

    private static void clearLine(Part p) {
        if (!isStyledAsCode(p))
            return;
        restyle(p, TextStyle::outsideCode);
        p.editor().setParagraphCodeTheme(p.paragraph(), null);
    }

    private static void styleFence(Line line, boolean visible) {
        CodeTheme theme = AppSettings.getInstance().codeThemeProperty().get();
        Color markerColor = theme.getTextColor().deriveColor(0, 1, 1, 0.6);
        CodeLook look = visible ? new CodeLook(markerColor, 11) : new CodeLook(Color.TRANSPARENT, 1);
        for (Part p : line.parts()) {
            restyle(p, s -> s.withCodeTheme(null).withCodeLook(look));
            p.editor().setParagraphCodeTheme(p.paragraph(), theme);
        }
    }

    private static void styleBody(List<Line> lines, Block block) {
        CodeTheme theme = AppSettings.getInstance().codeThemeProperty().get();
        TokenType[] tokens = SyntaxHighlighter.highlight(CodeBlocks.code(lines, block),
                Languages.forTag(CodeBlocks.tag(lines, block)));
        int offset = 0;
        for (int i = block.open() + 1; i < block.close(); i++) {
            for (Part p : lines.get(i).parts()) {
                int from = offset;
                if (p.length() > 0)
                    p.editor().restyle(p.offset(), p.length(), k -> colorFor(tokens[from + k], theme),
                            (old, color) -> old.withCodeTheme(theme)
                                    .withCodeLook(color == null ? null : new CodeLook(color, null)));
                p.editor().setParagraphCodeTheme(p.paragraph(), theme);
                offset += p.length();
            }
            offset++;
        }
    }

    private static Color colorFor(TokenType type, CodeTheme theme) {
        return type == null ? null : theme.tokenColor(type);
    }
}