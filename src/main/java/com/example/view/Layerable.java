package com.example.view;

import com.example.model.io.PageContent.FloatingContent;

import javafx.scene.Node;

public interface Layerable {
    String LEVEL_KEY = "layer.level";
    String CONTROL_KEY = "layer.control";
    String PUSH_KEY = "layer.pushesText";

    interface Control {
        boolean canMoveUp();

        boolean canMoveDown();

        void moveUp();

        void moveDown();
    }

    FloatingContent capture();

    void setHandleSuppressed(boolean suppressed);

    default void setSelected(boolean selected) {
    }

    default Node node() {
        return (Node) this;
    }

    default int getLevel() {
        Object v = node().getProperties().get(LEVEL_KEY);
        return v instanceof Integer i ? i : 0;
    }

    default void setLevel(int level) {
        node().getProperties().put(LEVEL_KEY, level);
    }

    default boolean isPushingText() {
        return Boolean.TRUE.equals(node().getProperties().get(PUSH_KEY));
    }

    default void setPushingText(boolean pushing) {
        node().getProperties().put(PUSH_KEY, pushing);
    }

    default Control getLayerControl() {
        Object c = node().getProperties().get(CONTROL_KEY);
        return c instanceof Control control ? control : null;
    }

    default void setLayerControl(Control control) {
        node().getProperties().put(CONTROL_KEY, control);
    }
}
