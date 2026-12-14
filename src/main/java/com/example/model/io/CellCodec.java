package com.example.model.io;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.fxmisc.richtext.model.Paragraph;
import org.fxmisc.richtext.model.StyledSegment;
import org.reactfx.util.Either;

import com.example.model.ParagraphStyle;
import com.example.model.ParagraphStyle.ListKind;
import com.example.model.TextStyle;
import com.example.model.io.PageContent.ParagraphContent;
import com.example.model.io.PageContent.RunContent;
import com.example.model.language.maths.MathObject;
import com.example.view.RichTextArea;

import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

public final class CellCodec {
    private static final String NULL = "-";

    private CellCodec() {
    }

    public static String encode(RichTextArea cell) {
        StringBuilder sb = new StringBuilder();
        boolean firstParagraph = true;
        for (Paragraph<ParagraphStyle, Either<String, MathObject>, TextStyle> p : cell.getParagraphs()) {
            if (!firstParagraph)
                sb.append('!');
            firstParagraph = false;
            sb.append(encodeLook(ParagraphStyle.orDefault(p.getParagraphStyle()))).append('#');

            boolean firstRun = true;
            for (StyledSegment<Either<String, MathObject>, TextStyle> seg : p.getStyledSegments()) {
                if (!firstRun)
                    sb.append('&');
                firstRun = false;
                String style = encodeStyle(seg.getStyle());
                seg.getSegment().unify(
                        text -> sb.append("T:").append(style).append(':').append(b64(text)),
                        math -> sb.append("M:").append(style).append(':')
                                .append(b64(MathObjectCodec.encode(math))));
            }
        }
        return sb.toString();
    }

    public static void decode(String encoded, RichTextArea cell) {
        PageContent.populate(cell, parse(encoded));
    }

    public static List<ParagraphContent> parse(String encoded) {
        List<ParagraphContent> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty())
            return out;
        try {
            for (String p : encoded.split("!", -1)) {
                int hash = p.indexOf('#');
                ParagraphStyle look = hash > 0 ? decodeLook(p.substring(0, hash)) : ParagraphStyle.DEFAULT;
                String runsPart = hash >= 0 ? p.substring(hash + 1) : p;
                ParagraphContent pc = new ParagraphContent(false, look);
                for (String run : runsPart.split("&")) {
                    if (run.isEmpty())
                        continue;
                    String[] parts = run.split(":", 3);
                    TextStyle style = decodeStyle(parts[1]);
                    String payload = parts.length > 2 ? unb64(parts[2]) : "";
                    if (parts[0].equals("M")) {
                        if (MathObjectCodec.isToken(payload))
                            pc.runs.add(RunContent.math(MathObjectCodec.decode(payload), style));
                    } else if (!payload.isEmpty()) {
                        pc.runs.add(RunContent.text(payload, style));
                    }
                }
                out.add(pc);
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        return out;
    }

    public static String serialize(List<ParagraphContent> paragraphs) {
        if (paragraphs == null || paragraphs.isEmpty())
            return "L#";
        StringBuilder sb = new StringBuilder();
        boolean firstParagraph = true;
        for (ParagraphContent p : paragraphs) {
            if (!firstParagraph)
                sb.append('!');
            firstParagraph = false;
            sb.append(encodeLook(p.style)).append('#');
            boolean firstRun = true;
            for (RunContent r : p.runs) {
                if (!r.isMath() && (r.text == null || r.text.isEmpty()))
                    continue;
                if (!firstRun)
                    sb.append('&');
                firstRun = false;
                String style = encodeStyle(r.style == null ? TextStyle.DEFAULT : r.style);
                if (r.isMath())
                    sb.append("M:").append(style).append(':').append(b64(MathObjectCodec.encode(r.math)));
                else
                    sb.append("T:").append(style).append(':').append(b64(r.text));
            }
        }
        return sb.toString();
    }

    public static String normalize(String encoded) {
        List<ParagraphContent> out = new ArrayList<>();
        for (ParagraphContent p : parse(encoded)) {
            ParagraphContent np = new ParagraphContent(false, p.style);
            for (RunContent r : p.runs) {
                TextStyle st = canonical(r.style);
                if (r.isMath()) {
                    np.runs.add(RunContent.math(r.math, st));
                    continue;
                }
                if (r.text == null || r.text.isEmpty())
                    continue;
                int n = np.runs.size();
                if (n > 0 && !np.runs.get(n - 1).isMath() && np.runs.get(n - 1).style.equals(st))
                    np.runs.set(n - 1, RunContent.text(np.runs.get(n - 1).text + r.text, st));
                else
                    np.runs.add(RunContent.text(r.text, st));
            }
            out.add(np);
        }
        return serialize(out);
    }

    private static TextStyle canonical(TextStyle s) {
        if (s == null)
            s = TextStyle.DEFAULT;
        Color ul = s.underline() ? canonColor(s.underlineColor()) : null;
        boolean dotted = s.underline() && s.underlineDotted();
        Integer size = s.fontSize() == null ? Integer.valueOf(12) : s.fontSize();
        Double shift = null;
        if (s.baselineShift() != null) {
            long pos = Math.round(-s.baselineShift() * 2);
            if (pos != 0)
                shift = -pos / 2.0;
        }
        return s.withUnderlineColor(ul).withUnderlineDotted(dotted).withFontSize(size).withBaselineShift(shift)
                .withTextColor(canonColor(s.textColor())).withHighlight(canonColor(s.highlight()))
                .withCodeTheme(null).withLink(null);
    }

    private static Color canonColor(Color c) {
        return c == null ? null : ColorUtil.fromHex(ColorUtil.toHex(c));
    }

    private static String encodeStyle(TextStyle s) {
        String base = String.join(",",
                flag(s.bold()), flag(s.italic()), flag(s.strikethrough()), flag(s.underline()),
                color(s.underlineColor()), flag(s.underlineDotted()), color(s.highlight()), color(s.textColor()),
                s.fontSize() == null ? NULL : String.valueOf(s.fontSize()),
                s.baselineShift() == null ? NULL : String.valueOf(s.baselineShift()));
        return s.fontFamily() == null ? base : base + "," + b64(s.fontFamily());
    }

    private static TextStyle decodeStyle(String encoded) {
        String[] f = encoded.split(",", -1);
        return TextStyle.DEFAULT
                .withBold(f[0].equals("1"))
                .withItalic(f[1].equals("1"))
                .withStrikethrough(f[2].equals("1"))
                .withUnderline(f[3].equals("1"))
                .withUnderlineColor(parseColor(f[4]))
                .withUnderlineDotted(f[5].equals("1"))
                .withHighlight(parseColor(f[6]))
                .withTextColor(parseColor(f[7]))
                .withFontSize(f[8].equals(NULL) ? null : Integer.valueOf(f[8]))
                .withBaselineShift(f[9].equals(NULL) ? null : Double.valueOf(f[9]))
                .withFontFamily(f.length > 10 && !f[10].equals(NULL) ? unb64(f[10]) : null);
        }

    private static String flag(boolean b) {
        return b ? "1" : "0";
    }

    private static String color(Color c) {
        return c == null ? NULL : ColorUtil.toHexWithOpacity(c);
    }

    private static Color parseColor(String s) {
        return NULL.equals(s) ? null : ColorUtil.fromHex(s);
    }

    private static String encodeLook(ParagraphStyle s) {
        String align = String.valueOf(alignChar(s.alignment()));
        if (s.chosen().withAlignment(TextAlignment.LEFT).equals(ParagraphStyle.DEFAULT))
            return align;
        return String.join(";", align,
                (s.list() == null ? "-" : s.list().name().substring(0, 1)) + "," + s.level() + "," + s.start(),
                String.valueOf(s.indent()), String.valueOf(s.lineSpacing()), String.valueOf(s.spaceBefore()),
                String.valueOf(s.spaceAfter()), String.valueOf(s.heading()));
    }

    private static ParagraphStyle decodeLook(String encoded) {
        ParagraphStyle s = ParagraphStyle.DEFAULT.withAlignment(alignFrom(encoded.charAt(0)));
        String[] f = encoded.split(";");
        if (f.length < 7)
            return s;
        String[] list = f[1].split(",");
        ListKind kind = list[0].equals("B") ? ListKind.BULLET : list[0].equals("N") ? ListKind.NUMBER : null;
        return s.withHeading(Integer.parseInt(f[6]))
                .withSpacing(Double.parseDouble(f[3]), Double.parseDouble(f[4]), Double.parseDouble(f[5]))
                .withIndent(Double.parseDouble(f[2]))
                .withList(kind, Integer.parseInt(list[1]), Integer.parseInt(list[2]));
    }

    private static char alignChar(TextAlignment a) {
        return switch (a == null ? TextAlignment.LEFT : a) {
            case CENTER -> 'C';
            case RIGHT -> 'R';
            case JUSTIFY -> 'J';
            default -> 'L';
        };
    }

    private static TextAlignment alignFrom(char c) {
        return switch (c) {
            case 'C' -> TextAlignment.CENTER;
            case 'R' -> TextAlignment.RIGHT;
            case 'J' -> TextAlignment.JUSTIFY;
            default -> TextAlignment.LEFT;
        };
    }

    private static String b64(String s) {
        return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    private static String unb64(String s) {
        return new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8);
    }
}