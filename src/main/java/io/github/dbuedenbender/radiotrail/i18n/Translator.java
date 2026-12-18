package io.github.dbuedenbender.radiotrail.i18n;

import java.io.Serializable;
import java.text.MessageFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** Immutable translation bundle and locale-bound formatting for one UI language. */
public final class Translator {

    private static final String BUNDLE = "io.github.dbuedenbender.radiotrail.i18n.messages";

    private final Locale locale;
    private final ResourceBundle bundle;

    Translator(Locale locale) {
        this.locale = locale;
        this.bundle = ResourceBundle.getBundle(BUNDLE, locale);
    }

    public Locale locale() {
        return locale;
    }

    public ResourceBundle bundle() {
        return bundle;
    }

    /** Formats with this translator's locale instead of changing the JVM-wide default locale. */
    public String format(String pattern, Object... args) {
        return String.format(locale, pattern, args);
    }

    public String t(String key, Object... args) {
        String pattern;
        try {
            pattern = bundle.getString(key);
        } catch (MissingResourceException e) {
            return "!" + key + "!";
        }
        return args.length == 0 ? pattern : new MessageFormat(pattern, locale).format(args);
    }

    public String opt(String key) {
        return bundle.containsKey(key) ? bundle.getString(key) : null;
    }

    /** Translates a language-neutral text into this translator's language; null yields null. */
    public String t(Text text) {
        if (text == null) {
            return null;
        }
        List<Serializable> args = text.args();
        return switch (text.kind()) {
            case LITERAL -> (String) args.get(0);
            case JOIN -> {
                StringBuilder sb = new StringBuilder();
                for (Serializable part : args) {
                    String s = part instanceof Text nested ? t(nested) : String.valueOf(part);
                    if (s != null && !s.isEmpty()) {
                        if (sb.length() > 0) {
                            sb.append(text.key());
                        }
                        sb.append(s);
                    }
                }
                yield sb.toString();
            }
            case DATE -> DateTimeFormatter.ofPattern(t(text.key()), locale)
                    .withZone(ZoneId.of((String) args.get(1))).format((Instant) args.get(0));
            case OPTIONAL -> bundle.containsKey(text.key()) ? t(text.key()) : t((String) args.get(0));
            case KEY -> {
                Object[] values = new Object[args.size()];
                for (int i = 0; i < values.length; i++) {
                    Object a = args.get(i);
                    values[i] = a instanceof Text nested ? t(nested) : a;
                }
                yield t(text.key(), values);
            }
        };
    }
}
