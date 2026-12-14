package com.example.model.settings;

public record Margins(double left, double top, double right, double bottom) {
    public Margins change(Margins from, Margins to) {
        return new Margins(from.left == to.left ? left : to.left, from.top == to.top ? top : to.top,
                from.right == to.right ? right : to.right, from.bottom == to.bottom ? bottom : to.bottom);
    }

    public boolean isValid() {
        return AppSettings.areMarginsValid(left, top, right, bottom);
    }
}
