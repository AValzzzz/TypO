package com.example.controller;

import java.text.Normalizer;
import java.util.Map;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.event.EventTarget;
import javafx.scene.Scene;
import javafx.scene.input.InputMethodEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

final class DeadKeys {
    private static final Map<String, String> COMBINING = Map.of(
            "^", "̂", "¨", "̈", "`", "̀", "´", "́", "~", "̃",
            "¸", "̧", "°", "̊", "ˇ", "̌");
    private static final Map<String, String> SPACING = Map.of("ˆ", "^", "˜", "~", "˚", "°");

    private String composing;
    private String pending;
    private boolean sending;

    static void install(Scene scene) {
        DeadKeys keys = new DeadKeys();
        scene.addEventFilter(InputMethodEvent.INPUT_METHOD_TEXT_CHANGED, keys::onComposition);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, keys::onPressed);
        scene.addEventFilter(KeyEvent.KEY_TYPED, keys::onTyped);
    }

    private void onComposition(InputMethodEvent e) {
        StringBuilder text = new StringBuilder();
        e.getComposed().forEach(run -> text.append(run.getText()));
        if (!e.getCommitted().isEmpty()) {
            composing = pending = null;
        } else if (!text.isEmpty()) {
            String accent = SPACING.getOrDefault(text.toString(), text.toString());
            composing = COMBINING.containsKey(accent) ? accent : null;
            pending = null;
        } else if (composing != null) {
            String ended = pending = composing;
            composing = null;
            Platform.runLater(() -> {
                if (pending == ended)
                    pending = null;
            });
        }
    }

    private void onPressed(KeyEvent e) {
        if (pending == null || e.getCode() != KeyCode.UNDEFINED || !e.getText().isEmpty())
            return;
        String accent = pending;
        pending = null;
        e.consume();
        send(e.getTarget(), accent);
    }

    private void onTyped(KeyEvent e) {
        if (sending || pending == null)
            return;
        String accent = pending;
        pending = null;
        String typed = e.getCharacter();
        if (typed.isEmpty() || Character.isISOControl(typed.charAt(0)) || e.isShortcutDown())
            return;
        e.consume();
        if (typed.equals(" ")) {
            send(e.getTarget(), accent);
            return;
        }
        String composed = Normalizer.normalize(typed + COMBINING.get(accent), Normalizer.Form.NFC);
        if (composed.length() == typed.length()) {
            send(e.getTarget(), composed);
        } else {
            send(e.getTarget(), accent);
            send(e.getTarget(), typed);
        }
    }

    private void send(EventTarget target, String character) {
        sending = true;
        try {
            Event.fireEvent(target, new KeyEvent(KeyEvent.KEY_TYPED, character, "", KeyCode.UNDEFINED,
                    false, false, false, false));
        } finally {
            sending = false;
        }
    }
}
