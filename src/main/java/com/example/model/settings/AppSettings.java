package com.example.model.settings;

import java.util.prefs.Preferences;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;

public class AppSettings {

    private static final Preferences PREFS = Preferences.userNodeForPackage(AppSettings.class);

    public static final double PX_PER_CM = 72.0 / 2.54;
    public static final double MAX_MARGIN_PAIR_CM = 19.0;
    private static final double DEFAULT_MARGIN_CM = 20.0 / PX_PER_CM;

    private static final AppSettings INSTANCE = new AppSettings();

    public static AppSettings getInstance() {
        return INSTANCE;
    }

    private final ObjectProperty<CodeTheme> codeTheme = new SimpleObjectProperty<>(CodeTheme.DARK);
    private final BooleanProperty showPageNumbers = new SimpleBooleanProperty(false);
    private final BooleanProperty spellCheck = new SimpleBooleanProperty(PREFS.getBoolean("spellCheck", true));

    private final DoubleProperty marginLeft = new SimpleDoubleProperty(DEFAULT_MARGIN_CM);
    private final DoubleProperty marginTop = new SimpleDoubleProperty(DEFAULT_MARGIN_CM);
    private final DoubleProperty marginRight = new SimpleDoubleProperty(DEFAULT_MARGIN_CM);
    private final DoubleProperty marginBottom = new SimpleDoubleProperty(DEFAULT_MARGIN_CM);

    private AppSettings() {
        for (CodeTheme theme : CodeTheme.values())
            if (theme.name().equals(PREFS.get("codeTheme", null)))
                codeTheme.set(theme);
        codeTheme.addListener((obs, was, is) -> PREFS.put("codeTheme", is.name()));

        spellCheck.addListener((obs, was, is) -> PREFS.putBoolean("spellCheck", is));

        useDefaults();
    }

    public void useDefaults() {
        showPageNumbers.set(PREFS.getBoolean("pageNumbers", false));
        Margins saved = new Margins(PREFS.getDouble("marginLeft", DEFAULT_MARGIN_CM),
                PREFS.getDouble("marginTop", DEFAULT_MARGIN_CM), PREFS.getDouble("marginRight", DEFAULT_MARGIN_CM),
                PREFS.getDouble("marginBottom", DEFAULT_MARGIN_CM));
        if (saved.isValid())
            setMarginsCm(saved.left(), saved.top(), saved.right(), saved.bottom());
    }

    public void rememberPageNumbers() {
        PREFS.putBoolean("pageNumbers", isShowPageNumbers());
    }

    public void rememberMargins(Margins before) {
        Margins now = getMargins();
        remember("marginLeft", before.left(), now.left());
        remember("marginTop", before.top(), now.top());
        remember("marginRight", before.right(), now.right());
        remember("marginBottom", before.bottom(), now.bottom());
    }

    private static void remember(String key, double before, double now) {
        if (before != now)
            PREFS.putDouble(key, now);
    }

    public ObjectProperty<CodeTheme> codeThemeProperty() { return codeTheme; }
    public BooleanProperty spellCheckProperty() { return spellCheck; }
    public boolean isSpellCheck() { return spellCheck.get(); }

    public BooleanProperty showPageNumbersProperty() { return showPageNumbers; }
    public boolean isShowPageNumbers() { return showPageNumbers.get(); }
    public void setShowPageNumbers(boolean value) { showPageNumbers.set(value); }

    public DoubleProperty marginLeftProperty() { return marginLeft; }
    public DoubleProperty marginTopProperty() { return marginTop; }
    public DoubleProperty marginRightProperty() { return marginRight; }
    public DoubleProperty marginBottomProperty() { return marginBottom; }

    public double getMarginLeft() { return marginLeft.get(); }
    public double getMarginTop() { return marginTop.get(); }
    public double getMarginRight() { return marginRight.get(); }
    public double getMarginBottom() { return marginBottom.get(); }


    public Margins getMargins() {
        return new Margins(getMarginLeft(), getMarginTop(), getMarginRight(), getMarginBottom());
    }

    public void setMarginsCm(double left, double top, double right, double bottom) {
        marginLeft.set(left);
        marginTop.set(top);
        marginRight.set(right);
        marginBottom.set(bottom);
    }

    public static boolean areMarginsValid(double left, double top, double right, double bottom) {
        return left >= 0 && top >= 0 && right >= 0 && bottom >= 0
                && left + right <= MAX_MARGIN_PAIR_CM
                && top + bottom <= MAX_MARGIN_PAIR_CM;
    }

    public static double cmToPx(double cm) {
        return cm * PX_PER_CM;
    }
}
