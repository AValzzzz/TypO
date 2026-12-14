package com.example.model.io;

import java.nio.file.Path;
import java.util.List;

public class DocumentSession {
    private Path currentFile;
    private DocumentState saved;
    private List<String> losses = List.of();

    public Path getCurrentFile() {
        return currentFile;
    }    

    public void setCurrentFile(Path currentFile) {
        this.currentFile = currentFile;
        this.losses = List.of();
    }

    public List<String> getLosses() {
        return losses;
    }

    public void setLosses(List<String> losses) {
        this.losses = losses;
    }

    public void markSaved(DocumentState state) {
        this.saved = state;
    }

    public boolean isModified(DocumentState state) {
        return !state.same(saved);
    }
}
