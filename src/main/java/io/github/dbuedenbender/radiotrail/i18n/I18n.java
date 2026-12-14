package io.github.dbuedenbender.radiotrail.i18n;

import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.prefs.Preferences;

/**
 * Central translation. Texts are in {@code i18n/messages*.properties} (UTF-8).
 * The selected language is stored in the user preferences.
 */
public final class I18n {

    public static final List<Locale> SUPPORTED = List.of(Locale.GERMAN, Locale.ENGLISH);

    private static final String BUNDLE = "io.github.dbuedenbender.radiotrail.i18n.messages";
    private static final String PREF_LANGUAGE = "language";
    /** Windows regional format at startup, e.g. for the number format in the CSV export. */
    private static final Locale SYSTEM_FORMAT = Locale.getDefault(Locale.Category.FORMAT);

    private static volatile Locale locale;
    private static volatile ResourceBundle bundle;

    static {
        apply(initialLocale());
    }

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
        bundle = ResourceBundle.getBundle(BUNDLE, newLocale);
        locale = newLocale;
        // Number and date format (String.format without a Locale) follow the UI language
        Locale.setDefault(Locale.Category.DISPLAY, newLocale);
        Locale.setDefault(Locale.Category.FORMAT, newLocale);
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
        return locale;
    }

    public static ResourceBundle bundle() {
        return bundle;
    }

    public static Locale systemFormat() {
        return SYSTEM_FORMAT;
    }

    /**
     * Text for the key; with arguments via {@link MessageFormat} ({0}, {1}, ...).
     * Numbers are best passed preformatted as strings.
     */
    public static String t(String key, Object... args) {
        String pattern;
        try {
            pattern = bundle.getString(key);
        } catch (MissingResourceException e) {
            return "!" + key + "!";
        }
        return args.length == 0 ? pattern : new MessageFormat(pattern, locale).format(args);
    }

    /** Translates a language-neutral text into the current language; null yields null. */
    public static String t(Text text) {
        if (text == null) {
            return null;
        }
        List<java.io.Serializable> args = text.args();
        return switch (text.kind()) {
            case LITERAL -> (String) args.get(0);
            case JOIN -> {
                StringBuilder sb = new StringBuilder();
                for (java.io.Serializable part : args) {
                    String s = part instanceof Text t ? t(t) : String.valueOf(part);
                    if (s != null && !s.isEmpty()) {
                        if (sb.length() > 0) {
                            sb.append(text.key());
                        }
                        sb.append(s);
                    }
                }
                yield sb.toString();
            }
            case DATE -> java.time.format.DateTimeFormatter.ofPattern(t(text.key()), locale)
                    .withZone(java.time.ZoneId.of((String) args.get(1))).format((java.time.Instant) args.get(0));
            case OPTIONAL -> bundle.containsKey(text.key()) ? t(text.key()) : t((String) args.get(0));
            case KEY -> {
                Object[] values = new Object[args.size()];
                for (int i = 0; i < values.length; i++) {
                    Object a = args.get(i);
                    values[i] = a instanceof Text t ? t(t) : a;
                }
                yield t(text.key(), values);
            }
        };
    }

    /** Optional text, e.g. for tooltips; null if the key is missing. */
    public static String opt(String key) {
        return bundle.containsKey(key) ? bundle.getString(key) : null;
    }
}
