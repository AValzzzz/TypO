package com.example.model.io;

import java.util.HashSet;
import java.util.Set;

import com.example.model.ListMarkers;
import com.example.model.ParagraphStyle;
import com.example.model.ParagraphStyle.ListKind;

final class WordLists {
    record Item(ListKind kind, int level, int number, String list) {
    }

    private final ListMarkers markers = new ListMarkers();


    private final Set<String> seen = new HashSet<>();

    ParagraphStyle read(ParagraphStyle style, Item item) {
        if (item == null) {
            markers.next(style, false);
            return style;
        }
        ParagraphStyle follows = style.withList(item.kind(), item.level(), 0);
        ParagraphStyle result = follows;
        if (item.kind() == ListKind.NUMBER && numberOf(follows) != item.number()) {
            ParagraphStyle resumes = follows.withStart(ParagraphStyle.CONTINUE);
            result = seen.contains(item.list()) && numberOf(resumes) == item.number() ? resumes
                    : follows.withStart(item.number());
        }
        seen.add(item.list());
        markers.next(result, false);
        return result;
    }

    private int numberOf(ParagraphStyle style) {
        ListMarkers trial = markers.copy();
        trial.next(style, false);
        return trial.number(style.level());
    }


    private int numbering;
    private boolean startsNew = true;

    String write(ParagraphStyle style, boolean rest, WordNumbering all) {
        markers.next(style, rest);
        if (style.list() == null || rest)
            return "";
        startsNew |= markers.startedNewList();
        int id = WordNumbering.BULLETS;
        if (style.list() == ListKind.NUMBER) {
            if (startsNew || numbering == 0)
                numbering = all.newList(style.level(), markers.number(style.level()));
            startsNew = false;
            id = numbering;
        }
        return "<w:numPr><w:ilvl w:val=\"" + style.level() + "\"/><w:numId w:val=\"" + id + "\"/></w:numPr>";
    }
}
