package com.example.controller;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.example.model.Page;
import com.example.model.io.DocumentExporter;
import com.example.model.io.DocumentSession;
import com.example.model.io.DocumentState;
import com.example.model.io.DocxDocumentWriter;
import com.example.model.io.PageContent;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;

final class Recovery {
    private static final Path FOLDER = Path.of(System.getProperty("user.home"), ".typo", "recovery");
    private static final Duration INTERVAL = Duration.seconds(30);
    record Found(Path document, Path info, Path original, List<String> losses, Instant time) {
    }

    private final List<Page> pages;
    private final DocumentSession session;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "recovery");
        t.setDaemon(true);
        return t;
    });
    private final Timeline timer = new Timeline(new KeyFrame(INTERVAL, e -> keep()));
    private final Path document, info;
    private DocumentState kept;
    private boolean exists;

    Recovery(List<Page> pages, DocumentSession session) {
        this.pages = pages;
        this.session = session;
        String name = ProcessHandle.current().pid() + "-" + System.currentTimeMillis();
        document = FOLDER.resolve(name + ".docx");
        info = FOLDER.resolve(name + ".properties");
        timer.setCycleCount(Animation.INDEFINITE);
    }

    void start() {
        timer.play();
    }

    void keep() {
        DocumentState now = DocumentExporter.snapshot(pages);
        if (pages.isEmpty() || !session.isModified(now) || now.same(kept))
            return;
        kept = now;
        exists = true;
        List<PageContent> content = DocumentExporter.contents(pages);
        Properties about = new Properties();
        about.setProperty("pid", String.valueOf(ProcessHandle.current().pid()));
        about.setProperty("started", startOf(ProcessHandle.current()));
        about.setProperty("losses", String.join(",", session.getLosses()));
        if (session.getCurrentFile() != null)
            about.setProperty("original", session.getCurrentFile().toAbsolutePath().toString());
        writer.execute(() -> {
            try {
                Files.createDirectories(FOLDER);
                new DocxDocumentWriter().write(content, document);
                try (OutputStream out = Files.newOutputStream(info)) {
                    about.store(out, null);
                }
            } catch (IOException | RuntimeException e) {
                System.err.println("Could not keep a copy of the document: " + e.getMessage());
            }
        });
    }

    void forget() {
        kept = null;
        if (!exists)
            return;
        exists = false;
        writer.execute(() -> delete(document, info));
    }

    void close() {
        timer.stop();
        forget();
        writer.shutdown();
        try {
            writer.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static List<Found> find() {
        List<Found> found = new ArrayList<>();
        if (!Files.isDirectory(FOLDER))
            return found;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(FOLDER, "*.properties")) {
            for (Path info : files) {
                Path document = info.resolveSibling(info.getFileName().toString().replace(".properties", ".docx"));
                Properties about = new Properties();
                try (InputStream in = Files.newInputStream(info)) {
                    about.load(in);
                }
                if (!Files.exists(document) || isRunning(about))
                    continue;
                String original = about.getProperty("original");
                String losses = about.getProperty("losses", "");
                found.add(new Found(document, info, original == null ? null : Path.of(original),
                        losses.isEmpty() ? List.of() : List.of(losses.split(",")),
                        Files.getLastModifiedTime(document).toInstant()));
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("Could not read " + FOLDER + ": " + e.getMessage());
        }
        found.sort(Comparator.comparing(Found::time).reversed());
        return found;
    }

    private static boolean isRunning(Properties about) {
        try {
            return ProcessHandle.of(Long.parseLong(about.getProperty("pid", "0")))
                    .filter(p -> p.isAlive() && startOf(p).equals(about.getProperty("started"))).isPresent();
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static String startOf(ProcessHandle process) {
        return process.info().startInstant().map(Instant::toString).orElse("");
    }

    Path adopt(Found found) throws IOException {
        Files.move(found.document(), document, StandardCopyOption.REPLACE_EXISTING);
        Files.move(found.info(), info, StandardCopyOption.REPLACE_EXISTING);
        exists = true;
        return document;
    }

    static void delete(Found found) {
        delete(found.document(), found.info());
    }

    private static void delete(Path... files) {
        for (Path file : files) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                System.err.println("Could not delete " + file + ": " + e.getMessage());
            }
        }
    }
}
