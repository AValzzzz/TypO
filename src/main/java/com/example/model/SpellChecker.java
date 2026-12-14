package com.example.model;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.lucene.analysis.hunspell.Dictionary;
import org.apache.lucene.analysis.hunspell.Hunspell;
import org.apache.lucene.analysis.hunspell.SortingStrategy;

import javafx.application.Platform;

public final class SpellChecker {
    public record Word(int start, int end, String text) {
    }

    private static final Pattern WORD = Pattern.compile("\\p{L}[\\p{L}\\p{M}'’-]*");
    private static final Path OWN_WORDS = Path.of(System.getProperty("user.home"), ".typo", "words.txt");
    private static final Set<String> ELIDED = Set.of("qu", "jusqu", "lorsqu", "puisqu", "quoiqu", "quelqu", "presqu");
    private static final int MAX_SUGGESTIONS = 5;

    private final Runnable onChecked;
    private final Map<String, Boolean> known = new ConcurrentHashMap<>();
    private final Set<String> ownWords = ConcurrentHashMap.newKeySet();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "spelling");
        t.setDaemon(true);
        return t;
    });
    private volatile Dictionary french, english;
    private Hunspell frenchWords, englishWords;

    public SpellChecker(Runnable onChecked) {
        this.onChecked = onChecked;
        try {
            if (Files.exists(OWN_WORDS))
                ownWords.addAll(Files.readAllLines(OWN_WORDS));
        } catch (IOException e) {
            System.err.println("Own words not read: " + e.getMessage());
        }
    }

    public List<Word> mistakes(String text) {
        List<Word> wrong = new ArrayList<>();
        Set<String> unknown = new HashSet<>();
        for (Word w : words(text)) {
            Boolean right = known.get(w.text());
            if (right == null)
                unknown.add(w.text());
            else if (!right)
                wrong.add(w);
        }
        if (!unknown.isEmpty())
            worker.execute(() -> check(unknown));
        return wrong;
    }

    private static List<Word> words(String text) {
        List<Word> words = new ArrayList<>();
        Matcher m = WORD.matcher(text);
        while (m.find()) {
            int end = m.end();
            while ("'’-".indexOf(text.charAt(end - 1)) >= 0)
                end--;
            if (end - m.start() > 1 && !isInCode(text, m.start(), end))
                words.add(new Word(m.start(), end, text.substring(m.start(), end).replace('’', '\'')));
        }
        return words;
    }

    private static boolean isInCode(String text, int start, int end) {
        char before = start > 0 ? text.charAt(start - 1) : ' ', after = end < text.length() ? text.charAt(end) : ' ';
        char next = end + 1 < text.length() ? text.charAt(end + 1) : ' ';
        return Character.isDigit(before) || Character.isDigit(after) || "\\@_/#.".indexOf(before) >= 0 && start > 0
                && (before != '.' || start > 1 && Character.isLetterOrDigit(text.charAt(start - 2)))
                || "@_/\\".indexOf(after) >= 0 || (after == '.' || after == ':') && (Character.isLetter(next)
                        || next == '/');
    }

    private void check(Set<String> words) {
        if (!load())
            return;
        boolean news = false;
        for (String word : words)
            if (!known.containsKey(word)) {
                known.put(word, isRight(word));
                news = true;
            }
        if (news)
            Platform.runLater(onChecked);
    }

    private boolean load() {
        if (englishWords != null)
            return true;
        try {
            french = dictionary("fr");
            english = dictionary("en_US");
            frenchWords = new Hunspell(french);
            englishWords = new Hunspell(english);
            return true;
        } catch (Exception e) {
            System.err.println("Dictionaries not read: " + e);
            worker.shutdown();
            return false;
        }
    }

    private static Dictionary dictionary(String name) throws Exception {
        try (InputStream rules = SpellChecker.class.getResourceAsStream("/com/example/spelling/" + name + ".aff");
                InputStream words = SpellChecker.class.getResourceAsStream("/com/example/spelling/" + name + ".dic")) {
            return new Dictionary(rules, List.of(words), false, SortingStrategy.inMemory());
        }
    }

    private boolean isRight(String word) {
        if (word.length() < 2 || word.equals(word.toUpperCase()) || ownWords.contains(word.toLowerCase())
                || frenchWords.spell(word) || englishWords.spell(word))
            return true;
        String[] parts = word.split("['-]+");
        if (parts.length < 2)
            return false;
        for (String part : parts)
            if (!ELIDED.contains(part.toLowerCase()) && !isRight(part))
                return false;
        return true;
    }

    public boolean isWrong(String word) {
        return Boolean.FALSE.equals(known.get(word));
    }

    public List<String> suggestions(String word, String around) {
        if (english == null)
            return List.of();
        Hunspell fr = new Hunspell(french), en = new Hunspell(english);
        int inFrench = 0, inEnglish = 0;
        for (Word w : words(around)) {
            inFrench += fr.spell(w.text()) ? 1 : 0;
            inEnglish += en.spell(w.text()) ? 1 : 0;
        }
        List<String> found = suggest(inEnglish > inFrench ? en : fr, word);
        if (found.isEmpty())
            found = suggest(inEnglish > inFrench ? fr : en, word);
        return found.subList(0, Math.min(MAX_SUGGESTIONS, found.size()));
    }

    private static List<String> suggest(Hunspell words, String word) {
        try {
            return words.suggest(word);
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    public void learn(String word) {
        ownWords.add(word.toLowerCase());
        known.clear();
        try {
            Files.createDirectories(OWN_WORDS.getParent());
            Files.write(OWN_WORDS, ownWords.stream().sorted().toList());
        } catch (IOException e) {
            System.err.println("Own words not saved: " + e.getMessage());
        }
    }
}
