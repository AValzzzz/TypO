package com.example.view;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import org.fxmisc.richtext.GenericStyledArea;
import org.fxmisc.richtext.TextExt;
import org.fxmisc.richtext.model.ReadOnlyStyledDocument;
import org.fxmisc.richtext.model.SegmentOps;
import org.fxmisc.richtext.model.StyleSpan;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;
import org.fxmisc.richtext.model.StyledDocument;
import org.fxmisc.richtext.model.StyledSegment;
import org.fxmisc.richtext.model.TextOps;
import org.fxmisc.richtext.util.UndoUtils;
import org.reactfx.SuspendableYes;
import org.reactfx.util.Either;

import com.example.model.ParagraphStyle;
import com.example.model.TextStyle;
import com.example.model.io.PageContent;
import com.example.model.io.PageContent.ParagraphContent;
import com.example.model.io.RichClipboard;
import com.example.model.language.maths.MathNodeFactory;
import com.example.model.language.maths.MathObject;
import com.example.model.language.maths.MathObjectSegmentOps;
import com.example.model.settings.CodeTheme;

import javafx.geometry.BoundingBox;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.IndexRange;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

public class RichTextArea extends GenericStyledArea<ParagraphStyle, Either<String, MathObject>, TextStyle> {
    private static final double OBJECT_GAP = 4, MIN_LINE = 20;
    private static final TextOps<Either<String, MathObject>, TextStyle> SEGMENT_OPS = SegmentOps
            .<TextStyle>styledTextOps()._or(new MathObjectSegmentOps(), (s1, s2) -> Optional.empty());

    private static boolean derived;

    private final SuspendableYes undoable = new SuspendableYes();
    private Shared shared;
    private boolean spanning;

    public RichTextArea() {
        super(ParagraphStyle.DEFAULT,
                ParagraphLook::apply,
                TextStyle.DEFAULT,
                SEGMENT_OPS,
                RichTextArea::createNode);
        setUndoManager(UndoUtils.richTextSuspendableUndoManager(this, undoable));
        forgetTypingStyleOnMove();
    }

    private static Node createNode(StyledSegment<Either<String, MathObject>, TextStyle> seg) {
        Node node = seg.getSegment().unify(str -> {
            TextExt text = new TextExt(str);
            text.setStyle(seg.getStyle().toCss());
            ParagraphLook.announceFont(text, seg.getStyle());
            return text;
        }, mathObject -> MathNodeFactory.render(mathObject, seg.getStyle()));
        TightTextShapes.track(node);
        return node;
    }

    public boolean hasSelection() {
        return getSelection().getLength() > 0;
    }

    public <T> Optional<T> commonValue(Function<TextStyle, T> property) {
        IndexRange sel = getSelection();
        if (sel.getLength() == 0)
            return Optional.ofNullable(property.apply(typingStyle()));
        Set<T> values = new HashSet<>();
        for (StyleSpan<TextStyle> span : getStyleSpans(sel.getStart(), sel.getEnd()))
            values.add(property.apply(span.getStyle()));

        return values.size() == 1 ? Optional.ofNullable(values.iterator().next()) : Optional.empty();
    }

    public void updateSelectionStyle(UnaryOperator<TextStyle> change) {
        IndexRange sel = getSelection();
        if (sel.getLength() == 0) {
            setTextInsertionStyle(change.apply(typingStyle()));
            return;
        }
        applyStyle(sel.getStart(), sel.getEnd(), change);
    }

    public <K> void restyle(int start, int length, IntFunction<K> keyAt, BiFunction<TextStyle, K, TextStyle> restyle) {
        StyleSpans<TextStyle> spans = getStyleSpans(start, start + length);
        StyleSpansBuilder<TextStyle> builder = new StyleSpansBuilder<>();
        boolean changed = false;
        int pos = 0;
        for (StyleSpan<TextStyle> span : spans) {
            int spanEnd = pos + span.getLength();
            int runStart = pos;
            while (runStart < spanEnd) {
                K key = keyAt.apply(runStart);
                int runEnd = runStart + 1;
                while (runEnd < spanEnd && Objects.equals(keyAt.apply(runEnd), key))
                    runEnd++;
                TextStyle old = span.getStyle();
                TextStyle next = restyle.apply(old, key);
                changed |= !next.equals(old);
                builder.add(next, runEnd - runStart);
                runStart = runEnd;
            }
            pos = spanEnd;
        }
        if (changed)
            setStyleSpans(start, builder.create());
    }

    public void applyStyle(int start, int end, UnaryOperator<TextStyle> change) {
        if (end <= start)
            return;

        StyleSpans<TextStyle> spans = getStyleSpans(start, end);
        StyleSpansBuilder<TextStyle> builder = new StyleSpansBuilder<>();

        for (StyleSpan<TextStyle> span : spans) {
            builder.add(change.apply(span.getStyle()), span.getLength());
        }

        setStyleSpans(start, builder.create());
    }

    public void insertMathObject(int position, MathObject obj, TextStyle style) {
        replace(position, position,
                ReadOnlyStyledDocument.fromSegment(Either.right(obj), null, style, SEGMENT_OPS));
    }

    public void appendStyledText(String text, TextStyle style) {
        int end = getLength();
        replace(end, end, ReadOnlyStyledDocument.fromString(text, null, style, SEGMENT_OPS));
    }

    public void appendMathObject(MathObject obj, TextStyle style) {
        insertMathObject(getLength(), obj, style);
    }

    private int[] selectedParagraphRange() {
        IndexRange sel = getSelection();
        int first = offsetToPosition(sel.getStart(), Bias.Forward).getMajor();
        int last = offsetToPosition(sel.getEnd(), Bias.Backward).getMajor();
        return new int[] { first, Math.max(first, last) };
    }

    public List<ParagraphStyle> selectedParagraphStyles() {
        int[] r = selectedParagraphRange();
        List<ParagraphStyle> styles = new ArrayList<>();
        for (int i = r[0]; i <= r[1]; i++)
            styles.add(ParagraphStyle.orDefault(getParagraph(i).getParagraphStyle()));
        return styles;
    }

    public <T> Optional<T> commonParagraphValue(Function<ParagraphStyle, T> property) {
        Set<T> values = new HashSet<>();
        for (ParagraphStyle s : selectedParagraphStyles())
            if (!s.codeBlock())
                values.add(property.apply(s));
        return values.size() == 1 ? Optional.ofNullable(values.iterator().next()) : Optional.empty();
    }

    public void updateSelectionParagraphStyle(UnaryOperator<ParagraphStyle> change) {
        int[] r = selectedParagraphRange();
        for (int i = r[0]; i <= r[1]; i++) {
            ParagraphStyle current = ParagraphStyle.orDefault(getParagraph(i).getParagraphStyle());
            if (current.codeBlock())
                continue;
            ParagraphStyle next = change.apply(current);
            if (!next.equals(current))
                setParagraphStyle(i, next);
        }
    }

    public void setParagraphCodeTheme(int paragraph, CodeTheme theme) {
        ParagraphStyle current = ParagraphStyle.orDefault(getParagraph(paragraph).getParagraphStyle());
        ParagraphStyle next = current.withCodeTheme(theme);
        if (!next.equals(current))
            setParagraphStyle(paragraph, next);
    }

    public int findOverflowOffset() {
        if (getScene() == null || getParagraphs().isEmpty())
            return -1;

        Insets in = getInsets();
        double viewport = getHeight() - in.getTop() - in.getBottom();
        Double estimate = totalHeightEstimateProperty().getValue();
        if (estimate != null && estimate < viewport - 30)
            return -1;

        scrollYToPixel(0);
        applyCss();
        layout();

        Point2D bottom = localToScreen(0, getHeight() - in.getBottom());
        if (bottom == null)
            return -1;
        double limit = bottom.getY() + 0.5;
        double zoom = (bottom.getY() - localToScreen(0, 0).getY()) / Math.max(1, getHeight() - in.getBottom());

        int count = getParagraphs().size();
        int k = -1;
        Bounds kBounds = null;
        for (int i = 0; i < count; i++) {
            Optional<Bounds> b = getParagraphBoundsOnScreen(i);
            if (b.isEmpty() || b.get().getMaxY() - spaceAfter(i) * zoom > limit) {
                k = i;
                kBounds = b.orElse(null);
                break;
            }
        }
        if (k < 0 || (k == 0 && kBounds == null))
            return -1;

        int start = position(k, 0).toOffset();
        int len = getParagraphLength(k);

        if (kBounds != null && kBounds.getMinY() < limit && len > 1) {
            int lo = 0, hi = len;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                Optional<Bounds> cb = getCharacterBoundsOnScreen(start + mid, start + mid + 1);
                if (cb.isPresent() && cb.get().getMaxY() <= limit)
                    lo = mid + 1;
                else
                    hi = mid;
            }
            if (lo > 0 && lo < len)
                return start + lo;
        }
        return start > 0 ? start : -1;
    }

    private double spaceAfter(int paragraph) {
        ParagraphStyle s = paragraphStyle(paragraph);
        return s.codeBlock() ? 0 : s.spaceAfter();
    }

    public Optional<Bounds> caretBoundsNow() {
        int paragraph = getCurrentParagraph(), column = getCaretColumn(), at = getCaretPosition();
        int length = getParagraphLength(paragraph);
        if (length == 0)
            return getParagraphBoundsOnScreen(paragraph)
                    .map(b -> new BoundingBox(b.getMinX(), b.getMinY(), 0, b.getHeight()));
        boolean before = column < length;
        return getCharacterBoundsOnScreen(before ? at : at - 1, before ? at + 1 : at)
                .map(b -> new BoundingBox(before ? b.getMinX() : b.getMaxX(), b.getMinY(), 0, b.getHeight()));
    }

    public List<Bounds> lineBoundsOnScreen(int start, int end) {
        List<Bounds> lines = new ArrayList<>();
        Position at = offsetToPosition(start, Bias.Forward);
        int paragraph = at.getMajor(), shift = start - at.getMinor();
        int from = start;
        while (from < end) {
            int line = lineIndex(paragraph, from - shift), to = from + 1;
            while (to < end && lineIndex(paragraph, to - shift) == line)
                to++;
            getCharacterBoundsOnScreen(from, to).ifPresent(lines::add);
            from = to;
        }
        return lines;
    }

    public void replaceKeepingStyle(int start, int end, String text) {
        TextStyle style = getStyleOfChar(start);
        ParagraphStyle paragraph = paragraphStyle(offsetToPosition(start, Bias.Forward).getMajor());
        replace(start, end, ReadOnlyStyledDocument.fromString(text, paragraph, style, SEGMENT_OPS));
    }

    public void makeRoom(List<SnapGuides.Rect> objects) {
        boolean pushed = false;
        for (int i = 0; i < getParagraphs().size() && !pushed; i++)
            pushed = paragraphStyle(i).push() > 0;
        if (getScene() == null || objects.isEmpty() && !pushed)
            return;
        for (int tries = 0; tries < 4; tries++) {
            scrollYToPixel(0);
            applyCss();
            layout();
            if (!pushAround(objects))
                return;
        }
        applyCss();
        layout();
    }

    private boolean pushAround(List<SnapGuides.Rect> objects) {
        double limit = getHeight() - getInsets().getBottom();
        List<Optional<Bounds>> bounds = new ArrayList<>();
        for (int i = 0; i < getParagraphs().size(); i++)
            bounds.add(getParagraphBoundsOnScreen(i).map(this::screenToLocal));
        double moved = 0;
        boolean changed = false;
        for (int i = 0; i < bounds.size() && bounds.get(i).isPresent(); i++) {
            Bounds b = bounds.get(i).get();
            ParagraphStyle style = paragraphStyle(i);
            double y = b.getMinY() + moved, height = b.getHeight() - style.push(), push = 0;
            for (SnapGuides.Rect r : objects)
                if (y + push < r.y() + r.h() + OBJECT_GAP && y + push + height - spaceAfter(i) > r.y())
                    push = r.y() + r.h() + OBJECT_GAP - y;
            if (i == 0 && y + push + Math.min(height, MIN_LINE) > limit)
                push = 0;
            if (Math.abs(push - style.push()) > 0.5) {
                int paragraph = i;
                double wanted = push;
                derive(() -> setParagraphStyle(paragraph, style.withPush(wanted)));
                moved += push - style.push();
                changed = true;
            }
        }
        return changed;
    }

    public double freeHeightOnScreen() {
        Point2D bottom = localToScreen(0, getHeight() - getInsets().getBottom());
        Optional<Bounds> last = getParagraphBoundsOnScreen(getParagraphs().size() - 1);
        return bottom == null || last.isEmpty() ? 0 : bottom.getY() - last.get().getMaxY();
    }

    public double freeWidthOnScreen() {
        Insets in = getInsets();
        Point2D left = localToScreen(in.getLeft(), 0);
        Point2D right = localToScreen(getWidth() - in.getRight(), 0);
        if (left == null || right == null)
            return 0;
        int last = getParagraphs().size() - 1;
        int len = getParagraphLength(last);
        if (len == 0)
            return right.getX() - left.getX();
        int line = getParagraphLinesCount(last) - 1;
        int lo = 0, hi = len - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (lineIndex(last, mid) < line)
                lo = mid + 1;
            else
                hi = mid;
        }
        int end = getLength();
        return getCharacterBoundsOnScreen(end - len + lo, end)
                .map(b -> right.getX() - left.getX() - b.getWidth()).orElse(0.0);
    }

    public double firstLineHeightOnScreen() {
        Optional<Bounds> b = getLength() > 0 && getParagraphLength(0) > 0
                ? getCharacterBoundsOnScreen(0, 1)
                : getParagraphBoundsOnScreen(0);
        return b.map(Bounds::getHeight).orElse(0.0);
    }

    public double firstWordWidthOnScreen() {
        String text = getParagraph(0).getText();
        int end = 0;
        while (end < text.length() && !Character.isWhitespace(text.charAt(end)))
            end++;
        if (end == 0)
            return 0;
        return getCharacterBoundsOnScreen(0, end).map(Bounds::getWidth).orElse(0.0);
    }

    public int paragraphsWithin(double heightOnScreen) {
        int count = getParagraphs().size();
        Optional<Bounds> first = getParagraphBoundsOnScreen(0);
        if (first.isEmpty())
            return 1;
        int n = 1;
        while (n < count) {
            Optional<Bounds> b = getParagraphBoundsOnScreen(n - 1);
            if (b.isEmpty() || b.get().getMaxY() - first.get().getMinY() > heightOnScreen)
                break;
            n++;
        }
        return n;
    }

    public StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> removeTail(int cut) {
        int end = getLength();
        StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> tail = subDocument(cut, end);
        deleteText(isParagraphStart(cut) && cut > 0 ? cut - 1 : cut, end);
        return tail;
    }

    public StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> removeHead(int paragraphs) {
        boolean all = paragraphs >= getParagraphs().size();
        int end = all ? getLength() : getAbsolutePosition(paragraphs, 0) - 1;
        StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> head = subDocument(0, end);
        ParagraphStyle next = all ? ParagraphStyle.DEFAULT : paragraphStyle(paragraphs);
        deleteText(0, all ? end : end + 1);
        setParagraphStyle(0, next);
        return head;
    }

    public boolean isParagraphStart(int offset) {
        return offsetToPosition(offset, Bias.Forward).getMinor() == 0;
    }

    public ParagraphStyle paragraphStyle(int paragraph) {
        return ParagraphStyle.orDefault(getParagraph(paragraph).getParagraphStyle());
    }

    public void prependDocument(StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> doc,
            boolean joined) {
        ParagraphStyle firstOld = paragraphStyle(0);
        replace(0, 0, doc);
        if (!joined) {
            insertText(doc.length(), "\n");
            setParagraphStyle(doc.getParagraphs().size(), firstOld);
        }
        applyParagraphStyles(0, stylesOf(doc));
    }

    public void appendDocument(StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> doc,
            boolean joined) {
        int at = getLength();
        int paragraph = getParagraphs().size() - 1;
        List<ParagraphStyle> styles = stylesOf(doc);
        if (!joined) {
            insertText(at++, "\n");
            paragraph++;
        } else if (at > 0) {
            styles.set(0, paragraphStyle(paragraph));
        }
        replace(at, at, doc);
        applyParagraphStyles(paragraph, styles);
    }

    public static List<ParagraphStyle> stylesOf(
            StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> doc) {
        List<ParagraphStyle> styles = new ArrayList<>();
        doc.getParagraphs().forEach(p -> styles.add(ParagraphStyle.orDefault(p.getParagraphStyle()).withPush(0)));
        return styles;
    }

    public void applyParagraphStyles(int first, List<ParagraphStyle> styles) {
        for (int i = 0; i < styles.size() && first + i < getParagraphs().size(); i++)
            if (!styles.get(i).equals(paragraphStyle(first + i)))
                setParagraphStyle(first + i, styles.get(i));
    }

    public static StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> plain(String text) {
        return ReadOnlyStyledDocument.fromString(text, ParagraphStyle.DEFAULT, TextStyle.DEFAULT, SEGMENT_OPS);
    }

    public interface Shared {
        void undo();

        void redo();

        void endUndoStep();

        void copySelection();

        void deleteSelection();

        RichTextArea replaceSelection();
    }

    public void share(Shared document) {
        setUndoManager(UndoUtils.noOpUndoManager());
        shared = document;
    }

    public void endUndoStep() {
        if (shared != null)
            shared.endUndoStep();
        else
            getUndoManager().preventMerge();
    }

    public void insertPlainParagraph() {
        int at = getCaretPosition();
        TextStyle plain = TextStyle.DEFAULT.withFontFamily(typingStyle().fontFamily());
        replace(at, at, ReadOnlyStyledDocument.fromString("\n", ParagraphStyle.DEFAULT, plain, SEGMENT_OPS));
        setParagraphStyle(getCurrentParagraph(), ParagraphStyle.DEFAULT);
        setTextInsertionStyle(plain);
    }

    public void styleParagraphText(int first, int last, UnaryOperator<TextStyle> change) {
        int start = getAbsolutePosition(first, 0);
        int end = getAbsolutePosition(last, getParagraphLength(last));
        applyStyle(start, end, change);
        if (getSelection().getLength() == 0)
            setTextInsertionStyle(change.apply(typingStyle()));
    }

    public boolean isSpanning() {
        return spanning;
    }

    public void setSpanning(boolean value) {
        spanning = value;
    }

    @Override
    public void undo() {
        setTextInsertionStyle(null);
        if (shared != null)
            shared.undo();
        else
            super.undo();
    }

    @Override
    public void redo() {
        setTextInsertionStyle(null);
        if (shared != null)
            shared.redo();
        else
            super.redo();
    }

    @Override
    public void copy() {
        IndexRange sel = getSelection();
        if (spanning)
            shared.copySelection();
        else if (sel.getLength() > 0)
            RichClipboard.put(subDocument(sel.getStart(), sel.getEnd()), stylesOf(subDocument(sel.getStart(),
                    sel.getEnd())));
    }

    @Override
    public void cut() {
        copy();
        if (spanning)
            shared.deleteSelection();
        else
            replaceSelection("");
    }

    @Override
    public void paste() {
        if (spanning) {
            shared.replaceSelection().paste();
            return;
        }
        List<ParagraphContent> copied = RichClipboard.get();
        if (copied.isEmpty())
            super.paste();
        else
            insert(copied);
    }

    public List<Integer> objectsIn(int paragraph, Predicate<MathObject> wanted) {
        List<Integer> columns = new ArrayList<>();
        int column = 0;
        for (Either<String, MathObject> seg : getParagraph(paragraph).getSegments()) {
            if (seg.isRight() && wanted.test(seg.getRight()))
                columns.add(column);
            column += SEGMENT_OPS.length(seg);
        }
        return columns;
    }

    public void showInstead(int offset, MathObject object) {
        Position at = offsetToPosition(offset, Bias.Forward);
        for (StyledSegment<Either<String, MathObject>, TextStyle> seg : subDocument(offset, offset + 1)
                .getParagraphs().get(0).getStyledSegments())
            if (seg.getSegment().isRight() && !seg.getSegment().getRight().equals(object))
                derive(() -> getContent().replace(offset, offset + 1, ReadOnlyStyledDocument.fromSegment(
                        Either.right(object), paragraphStyle(at.getMajor()), seg.getStyle(), SEGMENT_OPS)));
    }

    public void insert(List<ParagraphContent> paragraphs) {
        StyledDocument<ParagraphStyle, Either<String, MathObject>, TextStyle> doc = plain("");
        List<ParagraphStyle> styles = new ArrayList<>();
        for (ParagraphContent p : paragraphs) {
            if (!styles.isEmpty())
                doc = doc.concat(plain("\n"));
            styles.add(p.style);
            for (PageContent.RunContent run : p.runs)
                doc = doc.concat(run.isMath()
                        ? ReadOnlyStyledDocument.fromSegment(Either.right(run.math), ParagraphStyle.DEFAULT, run.style,
                                SEGMENT_OPS)
                        : ReadOnlyStyledDocument.fromString(run.text, ParagraphStyle.DEFAULT, run.style, SEGMENT_OPS));
        }

        IndexRange sel = getSelection();
        Position from = offsetToPosition(sel.getStart(), Bias.Forward);
        Position to = offsetToPosition(sel.getEnd(), Bias.Forward);
        boolean textBefore = from.getMinor() > 0;
        boolean textAfter = to.getMinor() < getParagraphLength(to.getMajor());
        ParagraphStyle first = paragraphStyle(from.getMajor()), last = paragraphStyle(to.getMajor());
        if (textAfter)
            styles.set(styles.size() - 1, last);
        if (textBefore)
            styles.set(0, first);
        replace(sel.getStart(), sel.getEnd(), doc);
        applyParagraphStyles(from.getMajor(), styles);
    }

    public TextStyle typingStyle() {
        return getTextStyleForInsertionAt(getCaretPosition());
    }

    private void forgetTypingStyleOnMove() {
        addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode().isNavigationKey())
                setTextInsertionStyle(null);
        });
        addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.PRIMARY)
                setTextInsertionStyle(null);
        });
        focusedProperty().addListener((obs, was, is) -> {
            if (!is && getScene() != null && getScene().getFocusOwner() != this)
                setTextInsertionStyle(null);
        });
    }

    public void derive(Runnable restyling) {
        undoable.suspendWhile(() -> runDerived(restyling));
    }

    public static void runDerived(Runnable restyling) {
        boolean outer = derived;
        derived = true;
        try {
            restyling.run();
        } finally {
            derived = outer;
        }
    }

    public static boolean isDerivedChange() {
        return derived;
    }
}
