package com.example.model;

import java.util.Arrays;
import java.util.Locale;

import com.example.model.ParagraphStyle.ListKind;

public final class ListMarkers {
    private static final String[] BULLETS = { "•", "◦", "▪" };

    private final int[] counters = new int[ParagraphStyle.MAX_LEVEL + 1];
    private boolean interrupted = true;
    private boolean newList;

    public String next(ParagraphStyle s, boolean rest) {
        newList = false;
        if (rest)
            return "";
        if (s.list() == null) {
            interrupted = true;
            return null;
        }
        int level = s.level();
        if (interrupted && s.start() != ParagraphStyle.CONTINUE) {
            Arrays.fill(counters, 0);
            newList = true;
        }
        interrupted = false;
        Arrays.fill(counters, level + 1, counters.length, 0);
        if (s.list() == ListKind.BULLET)
            return BULLETS[level % BULLETS.length];
        if (s.start() > 0) {
            counters[level] = s.start();
            newList = true;
        } else {
            counters[level]++;
        }
        return format(level, counters[level]) + ".";
    }

    public ListMarkers copy() {
        ListMarkers c = new ListMarkers();
        System.arraycopy(counters, 0, c.counters, 0, counters.length);
        c.interrupted = interrupted;
        return c;
    }

    public int number(int level) {
        return counters[level];
    }

    public boolean startedNewList() {
        return newList;
    }

    private static String format(int level, int n) {
        return switch (level % 3) {
            case 1 -> letters(n).toLowerCase(Locale.ROOT);
            case 2 -> roman(n).toLowerCase(Locale.ROOT);
            default -> String.valueOf(n);
        };
    }

    public static String letters(int n) {
        StringBuilder sb = new StringBuilder();
        while (n > 0) {
            n--;
            sb.insert(0, (char) ('A' + n % 26));
            n /= 26;
        }
        return sb.toString();
    }

    private static String roman(int n) {
        int[] v = { 1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1 };
        String[] s = { "M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I" };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < v.length; i++)
            while (n >= v[i]) {
                sb.append(s[i]);
                n -= v[i];
            }
        return sb.toString();
    }
}
