package io.github.dbuedenbender.radiotrail.i18n;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.prefs.Preferences;

/**
 * Central translation entry point. Translations and locale-bound number formatting live in an immutable
 * {@link Translator}; switching the language replaces it without changing the JVM-wide default locale.
 */
public final class I18n {

    public static final List<Locale> SUPPORTED = List.of(Locale.GERMAN, Locale.ENGLISH);

    private static final String PREF_LANGUAGE = "language";
    /** Windows regional format at startup, e.g. for the number format in the CSV export. */
    private static final Locale SYSTEM_FORMAT = Locale.getDefault(Locale.Category.FORMAT);

    private static volatile Translator translator = new Translator(initialLocale());

    private I18n() {
    }

    private static Locale initialLocale() {
        String saved = preferences().get(PREF_LANGUAGE, null);
        if (saved != null) {
            return Locale.forLanguageTag(saved);
        }
        return languageFor(Locale.getDefault(Locale.Category.DISPLAY));
    }

    /**
     * German for a German Windows display language, English for every other one. The DISPLAY category follows the
     * Windows display language; the plain default locale follows the regional format, which can differ.
     */
    static Locale languageFor(Locale systemDisplay) {
        return Locale.GERMAN.getLanguage().equals(systemDisplay.getLanguage()) ? Locale.GERMAN : Locale.ENGLISH;
    }

    private static Preferences preferences() {
        return Preferences.userNodeForPackage(I18n.class);
    }

    private static void apply(Locale newLocale) {
        translator = new Translator(newLocale);
    }

    /** Changes the language and saves it. The UI must be reloaded afterwards. */
    public static void select(Locale newLocale) {
        apply(newLocale);
        preferences().put(PREF_LANGUAGE, newLocale.getLanguage());
    }

    /** Changes the language without saving it (e.g. for tests). */
    public static void use(Locale newLocale) {
        apply(newLocale);
    }

    public static Locale locale() {
        return translator.locale();
    }

    public static ResourceBundle bundle() {
        return translator.bundle();
    }

    public static Translator translator() {
        return translator;
    }

    public static Locale systemFormat() {
        return SYSTEM_FORMAT;
    }

    /** Formats a number or text with the current UI locale. */
    public static String format(String pattern, Object... args) {
        return translator.format(pattern, args);
    }

    /** Text for the key; with arguments via {@link java.text.MessageFormat} ({0}, {1}, ...). */
    public static String t(String key, Object... args) {
        return translator.t(key, args);
    }

    /** Translates a language-neutral text into the current language; null yields null. */
    public static String t(Text text) {
        return translator.t(text);
    }

    /** Optional text, e.g. for tooltips; null if the key is missing. */
    public static String opt(String key) {
        return translator.opt(key);
    }
}
