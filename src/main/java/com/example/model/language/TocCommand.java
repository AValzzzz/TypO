package com.example.model.language;

public class TocCommand implements Command {
    @Override
    public boolean matches(String raw) {
        return "toc".equals(raw);
    }

    @Override
    public CommandResult apply(String raw) {
        return CommandResult.ofToc();
    }
}
