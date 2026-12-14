package com.example.model.io;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.w3c.dom.Element;

import com.example.model.ParagraphStyle;
import com.example.model.ParagraphStyle.ListKind;
import com.example.model.TextStyle;
import static com.example.model.io.Ooxml.W;
import static com.example.model.io.Ooxml.attr;
import static com.example.model.io.Ooxml.desc;
import static com.example.model.io.Ooxml.isTrue;
import static com.example.model.io.Ooxml.kid;
import static com.example.model.io.Ooxml.kids;
import static com.example.model.io.Ooxml.num;
import static com.example.model.io.Ooxml.wval;

import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

final class WordStyles {
    static final double DEF_SIZE = 12;

    private final WordPackage pkg;
    private final Map<String, Element> styles = new HashMap<>();
    private String defaultParaStyle;
    private Element defRpr;
    private Element defPpr;
    private final Map<String, String> numAbstract = new HashMap<>();
    private final Map<String, Map<Integer, String>> absFmt = new HashMap<>();
    private final Map<String, Integer> starts = new HashMap<>();
    private final Map<String, int[]> counters = new HashMap<>();

    WordStyles(WordPackage pkg) {
        this.pkg = pkg;
        loadStyles();
        loadNumbering();
    }

    private void loadStyles() {
        byte[] b = pkg.partByType("/styles", "word/styles.xml");
        if (b == null)
            return;
        try {
            Element root = Ooxml.parse(b).getDocumentElement();
            Element dd = kid(root, W, "docDefaults");
            if (dd != null) {
                Element rd = kid(dd, W, "rPrDefault");
                Element pd = kid(dd, W, "pPrDefault");
                defRpr = rd == null ? null : kid(rd, W, "rPr");
                defPpr = pd == null ? null : kid(pd, W, "pPr");
            }
            for (Element st : kids(root, W, "style")) {
                String id = attr(st, W, "styleId");
                styles.put(id, st);
                if ("paragraph".equals(attr(st, W, "type")) && isTrue(attr(st, W, "default")))
                    defaultParaStyle = id;
            }
        } catch (Exception ignored) {
        }
    }

    private void loadNumbering() {
        byte[] b = pkg.partByType("/numbering", "word/numbering.xml");
        if (b == null)
            return;
        try {
            Element root = Ooxml.parse(b).getDocumentElement();
            for (Element an : kids(root, W, "abstractNum")) {
                Map<Integer, String> lv = new HashMap<>();
                for (Element l : kids(an, W, "lvl")) {
                    int level = (int) num(attr(l, W, "ilvl"), 0);
                    lv.put(level, wval(kid(l, W, "numFmt")));
                    starts.put("abs" + attr(an, W, "abstractNumId") + "/" + level,
                            (int) num(wval(kid(l, W, "start")), 1));
                }
                absFmt.put(attr(an, W, "abstractNumId"), lv);
            }
            for (Element n : kids(root, W, "num")) {
                numAbstract.put(attr(n, W, "numId"), wval(kid(n, W, "abstractNumId")));
                for (Element o : kids(n, W, "lvlOverride")) {
                    Element start = kid(o, W, "startOverride");
                    if (start != null)
                        starts.put(attr(n, W, "numId") + "/" + attr(o, W, "ilvl"), (int) num(wval(start), 1));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private String effStyle(String id) {
        return id != null ? id : defaultParaStyle;
    }

    private void addStyleChain(List<Element> outList, String id, boolean rpr) {
        int guard = 0;
        while (id != null && guard++ < 20) {
            Element st = styles.get(id);
            if (st == null)
                break;
            Element pr = kid(st, W, rpr ? "rPr" : "pPr");
            if (pr != null)
                outList.add(pr);
            String based = wval(kid(st, W, "basedOn"));
            id = based.isEmpty() ? null : based;
        }
    }

    List<Element> pprChain(Element pPr, String pStyle) {
        List<Element> l = new ArrayList<>();
        if (pPr != null)
            l.add(pPr);
        addStyleChain(l, effStyle(pStyle), false);
        if (defPpr != null)
            l.add(defPpr);
        return l;
    }

    static Element find(List<Element> chain, String local) {
        for (Element e : chain) {
            Element k = kid(e, W, local);
            if (k != null)
                return k;
        }
        return null;
    }

    static boolean isOn(Element toggle) {
        if (toggle == null)
            return false;
        String v = wval(toggle);
        return !(v.equals("0") || v.equals("false") || v.equals("off"));
    }

    static String styleId(Element pr, String local) {
        String v = wval(kid(pr, W, local));
        return v.isEmpty() ? null : v;
    }

    private static Color color(Element e, String attribute) {
        String exact = attr(e, Ooxml.TYPO, "rgba");
        return exact.matches("[0-9A-F]{8}") ? ColorUtil.fromHex(exact) : hexColor(attr(e, W, attribute));
    }

    private static Color hexColor(String v) {
        if (v == null || !v.matches("[0-9A-Fa-f]{6}"))
            return null;
        return ColorUtil.fromHex(v.toUpperCase(Locale.ROOT));
    }

    private static Color highlightColor(String name) {
        return switch (name) {
            case "yellow" -> Color.YELLOW;
            case "green" -> Color.LIME;
            case "cyan" -> Color.CYAN;
            case "magenta" -> Color.MAGENTA;
            case "blue" -> Color.BLUE;
            case "red" -> Color.RED;
            case "darkBlue" -> Color.DARKBLUE;
            case "darkCyan" -> Color.DARKCYAN;
            case "darkGreen" -> Color.DARKGREEN;
            case "darkMagenta" -> Color.DARKMAGENTA;
            case "darkRed" -> Color.DARKRED;
            case "darkYellow" -> Color.web("#808000");
            case "darkGray" -> Color.DARKGRAY;
            case "lightGray" -> Color.LIGHTGRAY;
            case "black" -> Color.BLACK;
            case "white" -> Color.WHITE;
            default -> null;
        };
    }

    TextStyle runStyle(Element rPr, String rStyle, String pStyle, boolean link) {
        List<Element> chain = new ArrayList<>();
        if (rPr != null)
            chain.add(rPr);
        addStyleChain(chain, rStyle, true);
        addStyleChain(chain, effStyle(pStyle), true);
        if (defRpr != null)
            chain.add(defRpr);
        List<Element> direct = rPr == null ? List.of() : List.of(rPr);
        return styleFrom(chain, link ? direct : chain);
    }

    TextStyle mathStyle(Element container) {
        List<Element> chain = new ArrayList<>();
        Element rpr = desc(container, W, "rPr");
        if (rpr != null)
            chain.add(rpr);
        if (defRpr != null)
            chain.add(defRpr);
        return styleFrom(chain, chain).withFontFamily(null);
    }

    private TextStyle styleFrom(List<Element> chain, List<Element> colorChain) {
        TextStyle s = TextStyle.DEFAULT
                .withBold(isOn(find(chain, "b")))
                .withItalic(isOn(find(chain, "i")))
                .withStrikethrough(isOn(find(chain, "strike")) || isOn(find(chain, "dstrike")));

        Element u = find(colorChain, "u");
        if (u != null) {
            String v = wval(u);
            if (!v.isEmpty() && !v.equals("none"))
                s = s.withUnderline(true).withUnderlineDotted(v.startsWith("dot"))
                        .withUnderlineColor(color(u, "color"));
        }

        Element shd = find(chain, "shd");
        Color hl = shd == null ? null : color(shd, "fill");
        if (hl == null)
            hl = highlightColor(wval(find(chain, "highlight")));
        if (hl != null)
            s = s.withHighlight(hl);

        Element col = find(colorChain, "color");
        Color c = col == null ? null : color(col, "val");
        if (c != null)
            s = s.withTextColor(c);

        Element sz = find(chain, "sz");
        double pts = sz == null ? DEF_SIZE : num(wval(sz), DEF_SIZE * 2) / 2.0;
        s = s.withFontSize(Math.max(1, (int) Math.round(pts)));

        double shift = 0;
        Element pos = find(chain, "position");
        if (pos != null) {
            long p = (long) num(wval(pos), 0);
            if (p != 0)
                shift = -p / 2.0;
        }
        if (shift == 0) {
            String va = wval(find(chain, "vertAlign"));
            if (va.equals("superscript"))
                shift = -4.0;
            else if (va.equals("subscript"))
                shift = 4.0;
        }
        if (shift != 0)
            s = s.withBaselineShift(shift);

        String font = fontOf(chain);
        if (font != null)
            s = s.withFontFamily(font);

        return s;
    }

    static TextAlignment alignment(List<Element> pchain) {
        return switch (wval(find(pchain, "jc"))) {
            case "center" -> TextAlignment.CENTER;
            case "right", "end" -> TextAlignment.RIGHT;
            case "both", "distribute" -> TextAlignment.JUSTIFY;
            default -> TextAlignment.LEFT;
        };
    }

    WordLists.Item listItem(List<Element> pchain) {
        Element np = find(pchain, "numPr");
        String numId = np == null ? "" : wval(kid(np, W, "numId"));
        if (numId.isEmpty() || numId.equals("0"))
            return null;
        int lvl = Math.clamp((int) num(wval(kid(np, W, "ilvl")), 0), 0, ParagraphStyle.MAX_LEVEL);
        String abs = numAbstract.get(numId);
        String fmt = abs == null ? "bullet" : absFmt.getOrDefault(abs, Map.of()).getOrDefault(lvl, "decimal");
        if (fmt.equals("none"))
            return null;
        int[] cnt = counters.computeIfAbsent(numId, k -> new int[ParagraphStyle.MAX_LEVEL + 1]);
        cnt[lvl] = cnt[lvl] == 0 ? starts.getOrDefault(numId + "/" + lvl, starts.getOrDefault("abs" + abs + "/" + lvl, 1))
                : cnt[lvl] + 1;
        for (int i = lvl + 1; i < cnt.length; i++)
            cnt[i] = 0;
        return new WordLists.Item(fmt.equals("bullet") ? ListKind.BULLET : ListKind.NUMBER, lvl, cnt[lvl], numId);
    }

    ParagraphStyle look(List<Element> pchain, String pStyle) {
        ParagraphStyle s = ParagraphStyle.DEFAULT.withAlignment(alignment(pchain));
        double before = spacing(pchain, "before", 0) / 20, after = spacing(pchain, "after", 0) / 20;
        double line = 1;
        if (!List.of("exact", "atLeast").contains(spacingText(pchain, "lineRule")))
            line = Math.clamp(Math.round(spacing(pchain, "line", 240) / 0.24) / 1000.0, 0.7, 4);
        s = s.withSpacing(line, Math.clamp(before, 0, 200), Math.clamp(after, 0, 200));
        int heading = heading(pchain, pStyle);
        if (heading > 0)
            return s.withHeading(heading, s.spaceBefore(), s.spaceAfter());
        for (Element e : pchain) {
            Element ind = kid(e, W, "ind");
            String left = attr(ind, W, "left").isEmpty() ? attr(ind, W, "start") : attr(ind, W, "left");
            if (!left.isEmpty())
                return s.withIndent(num(left, 0) / 20);
        }
        return s;
    }

    private static double spacing(List<Element> pchain, String attribute, double byDefault) {
        return num(spacingText(pchain, attribute), byDefault);
    }

    private static String spacingText(List<Element> pchain, String attribute) {
        for (Element e : pchain) {
            String v = attr(kid(e, W, "spacing"), W, attribute);
            if (!v.isEmpty())
                return v;
        }
        return "";
    }

    private int heading(List<Element> pchain, String pStyle) {
        Element level = find(pchain, "outlineLvl");
        if (level != null) {
            int n = (int) num(wval(level), 9) + 1;
            return n >= 1 && n <= 3 ? n : 0;
        }
        Element style = styles.get(effStyle(pStyle));
        String name = style == null ? "" : wval(kid(style, W, "name")).toLowerCase(Locale.ROOT);
        return name.matches("heading [1-3]") ? name.charAt(8) - '0' : 0;
    }

    private String fontOf(List<Element> chain) {
        for (Element pr : chain) {
            if (pr == defRpr)
                continue;
            Element f = kid(pr, W, "rFonts");
            if (f == null)
                continue;
            if (!attr(f, W, "asciiTheme").isEmpty() || !attr(f, W, "hAnsiTheme").isEmpty())
                return null;
            String name = attr(f, W, "ascii");
            if (name.isEmpty())
                name = attr(f, W, "hAnsi");
            if (!name.isEmpty())
                return name;
        }
        return null;
    }
}
