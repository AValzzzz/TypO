package com.example.model;

import java.util.ArrayList;
import java.util.List;

import com.example.model.language.maths.MathObject;

public final class Toc {
    public static final int OBJECTS = 30;
    private static final int ENTRIES_PER_OBJECT = 5;

    public record Entry(int level, String title, int page, int number) {
    }

    private Toc() {
    }

    public static boolean isToc(MathObject o) {
        return o != null && o.getType() == MathObject.Type.TOC;
    }

    public static MathObject blank() {
        return new MathObject(MathObject.Type.TOC, "");
    }

    public static MathObject object(List<Entry> all, int index, int count, double width) {
        int from = Math.min(all.size(), index * ENTRIES_PER_OBJECT);
        int to = index == count - 1 ? all.size() : Math.min(all.size(), from + ENTRIES_PER_OBJECT);
        StringBuilder raw = new StringBuilder().append(Math.round(width));
        if (all.isEmpty() && index == 0)
            raw.append("\n?");
        for (Entry e : all.subList(from, to))
            raw.append('\n').append(e.level()).append('\t').append(e.page()).append('\t').append(e.number())
                    .append('\t').append(e.title());
        return new MathObject(MathObject.Type.TOC, raw.toString());
    }

    public static double width(MathObject o) {
        String first = o.getRaw().split("\n", 2)[0];
        return first.isEmpty() ? 0 : Double.parseDouble(first);
    }

    public static boolean isEmptyTable(MathObject o) {
        return o.getRaw().endsWith("\n?");
    }

    public static List<Entry> entries(MathObject o) {
        List<Entry> entries = new ArrayList<>();
        String[] lines = o.getRaw().split("\n");
        for (int i = 1; i < lines.length; i++) {
            String[] f = lines[i].split("\t", 4);
            if (f.length == 4)
                entries.add(new Entry(Integer.parseInt(f[0]), f[3], Integer.parseInt(f[1]), Integer.parseInt(f[2])));
        }
        return entries;
    }
}
