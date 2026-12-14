package com.example.model.settings;

public final class HeaderFooter {
    private static final HeaderFooter INSTANCE = new HeaderFooter();

    public record Content(String header, String footer, boolean hiddenOnFirst) {
        public static final Content EMPTY = new Content("", "", false);

        public String text(boolean top) {
            return top ? header : footer;
        }

        public Content withText(boolean top, String text) {
            return new Content(top ? text : header, top ? footer : text, hiddenOnFirst);
        }

        public Content withHiddenOnFirst(boolean hidden) {
            return new Content(header, footer, hidden);
        }
    }

    private Content content = Content.EMPTY;

    private HeaderFooter() {
    }

    public static HeaderFooter getInstance() {
        return INSTANCE;
    }

    public Content get() {
        return content;
    }

    public void set(Content content) {
        this.content = content;
    }
}
