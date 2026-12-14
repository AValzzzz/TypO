package com.example.controller;

import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import com.example.model.ListMarkers;
import com.example.model.Page;
import com.example.model.ParagraphStyle;
import com.example.view.CoalescedTask;
import com.example.view.RichTextArea;

final class ListUpdater {
    private final Runnable update;
    private final CoalescedTask task;

    private ListUpdater(Runnable update) {
        this.update = update;
        task = new CoalescedTask(update);
    }

    static ListUpdater ofPages(Supplier<List<Page>> pages) {
        return new ListUpdater(() -> {
            ListMarkers markers = new ListMarkers();
            for (Page p : pages.get())
                update(p.getEditor(), markers, p.joinsPrevious());
        });
    }

    static void install(RichTextArea area) {
        ListUpdater updater = new ListUpdater(() -> update(area, new ListMarkers(), false));
        area.richChanges().subscribe(c -> {
            if (!RichTextArea.isDerivedChange())
                updater.schedule();
        });
    }

    void updateNow() {
        update.run();
    }

    void schedule() {
        task.schedule();
    }

    private static void update(RichTextArea area, ListMarkers markers, boolean startsWithRest) {
        for (int i = 0; i < area.getParagraphs().size(); i++) {
            ParagraphStyle style = area.paragraphStyle(i);
            String marker = markers.next(style.codeBlock() ? ParagraphStyle.DEFAULT : style, i == 0 && startsWithRest);
            if (!Objects.equals(marker, style.marker())) {
                int paragraph = i;
                area.derive(() -> area.setParagraphStyle(paragraph, style.withMarker(marker)));
            }
        }
    }
}
