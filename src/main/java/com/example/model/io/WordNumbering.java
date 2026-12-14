package com.example.model.io;

import com.example.model.ParagraphStyle;

final class WordNumbering {
    static final int BULLETS = 1;

    private static final String[] BULLET = { "\u2022", "\u25E6", "\u25AA" };
    private static final String[] NUMBER = { "decimal", "lowerLetter", "lowerRoman" };

    private final StringBuilder lists = new StringBuilder();
    private int last = BULLETS;

    int newList(int level, int start) {
        int id = ++last;
        lists.append("<w:num w:numId=\"").append(id).append("\"><w:abstractNumId w:val=\"1\"/>");
        for (int i = 0; i <= ParagraphStyle.MAX_LEVEL; i++)
            lists.append("<w:lvlOverride w:ilvl=\"").append(i).append("\"><w:startOverride w:val=\"")
                    .append(i == level ? start : 1).append("\"/></w:lvlOverride>");
        lists.append("</w:num>");
        return id;
    }

    String xml() {
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                .append("<w:numbering xmlns:w=\"").append(Ooxml.W).append("\">");
        for (int kind = 0; kind < 2; kind++) {
            x.append("<w:abstractNum w:abstractNumId=\"").append(kind)
                    .append("\"><w:multiLevelType w:val=\"hybridMultilevel\"/>");
            for (int i = 0; i <= ParagraphStyle.MAX_LEVEL; i++) {
                boolean bullet = kind == 0;
                x.append("<w:lvl w:ilvl=\"").append(i).append("\"><w:start w:val=\"1\"/><w:numFmt w:val=\"")
                        .append(bullet ? "bullet" : NUMBER[i % 3]).append("\"/><w:lvlText w:val=\"")
                        .append(bullet ? BULLET[i % 3] : "%" + (i + 1) + ".")
                        .append("\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"")
                        .append(Ooxml.twips(ParagraphStyle.LIST_STEP * (i + 1))).append("\" w:hanging=\"")
                        .append(Ooxml.twips(ParagraphStyle.MARKER_WIDTH)).append("\"/></w:pPr></w:lvl>");
            }
            x.append("</w:abstractNum>");
        }
        return x.append("<w:num w:numId=\"").append(BULLETS).append("\"><w:abstractNumId w:val=\"0\"/></w:num>")
                .append(lists).append("</w:numbering>").toString();
    }
}
