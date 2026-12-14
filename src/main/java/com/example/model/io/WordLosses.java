package com.example.model.io;

import static com.example.model.io.Ooxml.A;
import static com.example.model.io.Ooxml.W;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

final class WordLosses {
    private final List<String> found = new ArrayList<>();

    private WordLosses() {
    }

    static List<String> of(Map<String, byte[]> parts, String docPath, boolean madeByTypO) {
        WordLosses losses = new WordLosses();
        try {
            losses.inspect(parts, Ooxml.parse(parts.get(docPath)));
        } catch (Exception ignored) {
        }
        if (!madeByTypO)
            losses.found.add("loss.formatting");
        return List.copyOf(losses.found);
    }

    private void inspect(Map<String, byte[]> parts, Document doc) throws Exception {
        String folder = "word/";
        Set<String> headers = new HashSet<>(), footers = new HashSet<>();
        boolean header = false, footer = false;
        for (Map.Entry<String, byte[]> part : parts.entrySet()) {
            String name = part.getKey();
            if (!name.startsWith(folder) || !name.endsWith(".xml"))
                continue;
            if (name.startsWith("header", folder.length()))
                header |= isLost(Ooxml.parse(part.getValue()), headers);
            else if (name.startsWith("footer", folder.length()))
                footer |= isLost(Ooxml.parse(part.getValue()), footers);
        }
        add(header && has(doc, W, "headerReference"), "loss.headers");
        add(footer && has(doc, W, "footerReference"), "loss.footers");
        add(has(doc, W, "footnoteReference") || has(doc, W, "endnoteReference"), "loss.notes");
        add(has(doc, W, "commentReference"), "loss.comments");
        add(has(doc, W, "ins") || has(doc, W, "del") || has(doc, W, "moveFrom"), "loss.changes");
        add(hasGraphics(doc) || has(doc, W, "object") || has(doc, W, "pict"), "loss.objects");
        add(hasColumns(doc), "loss.columns");
        add(hasOtherPageSize(doc), "loss.pageSize");
    }

    private void add(boolean present, String key) {
        if (present)
            found.add(key);
    }

    private static boolean has(Document doc, String ns, String local) {
        return doc.getElementsByTagNameNS(ns, local).getLength() > 0;
    }

    private static boolean isLost(Document part, Set<String> known) {
        StringBuilder text = new StringBuilder();
        NodeList texts = part.getElementsByTagNameNS(W, "t");
        for (int i = 0; i < texts.getLength(); i++)
            if (!inside(texts.item(i), "fldSimple"))
                text.append(texts.item(i).getTextContent());
        if (text.codePoints().anyMatch(Character::isLetter))
            known.add(text.toString());
        return known.size() > 1 || has(part, W, "tbl") || has(part, W, "pict") || has(part, Ooxml.WP, "anchor");
    }

    private static boolean inside(Node node, String local) {
        for (Node n = node.getParentNode(); n != null; n = n.getParentNode())
            if (local.equals(n.getLocalName()))
                return true;
        return false;
    }

    private static boolean hasGraphics(Document doc) {
        NodeList data = doc.getElementsByTagNameNS(A, "graphicData");
        for (int i = 0; i < data.getLength(); i++) {
            String uri = ((Element) data.item(i)).getAttribute("uri");
            if (!uri.endsWith("/picture") && !uri.equals(Ooxml.WPS))
                return true;
        }
        return false;
    }

    private static boolean hasColumns(Document doc) {
        NodeList cols = doc.getElementsByTagNameNS(W, "cols");
        for (int i = 0; i < cols.getLength(); i++)
            if (Ooxml.num(Ooxml.attr((Element) cols.item(i), W, "num"), 1) > 1)
                return true;
        return false;
    }

    private static boolean hasOtherPageSize(Document doc) {
        NodeList sizes = doc.getElementsByTagNameNS(W, "pgSz");
        for (int i = 0; i < sizes.getLength(); i++) {
            double w = Ooxml.num(Ooxml.attr((Element) sizes.item(i), W, "w"), 11906);
            double h = Ooxml.num(Ooxml.attr((Element) sizes.item(i), W, "h"), 16838);
            if (Math.abs(Math.min(w, h) - 11906) > 60 || Math.abs(Math.max(w, h) - 16838) > 60)
                return true;
        }
        return false;
    }
}
