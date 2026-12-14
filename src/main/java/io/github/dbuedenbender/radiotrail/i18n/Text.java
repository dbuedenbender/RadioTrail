package io.github.dbuedenbender.radiotrail.i18n;

import java.io.Serializable;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Language-neutral text: domain classes return a translation key with parameters instead of a finished sentence.
 * Translation happens only on display ({@link I18n#t(Text)}), so the language is correct even after a change.
 *
 * @param kind kind of text
 * @param key  key (KEY, OPTIONAL), separator (JOIN) or pattern key (DATE); null for LITERAL
 * @param args parameters: strings, numbers or further texts (translated along with it)
 */
public record Text(Kind kind, String key, List<Serializable> args) implements Serializable {

    public enum Kind {
        /** Translation key with parameters ({0}, {1} …). */
        KEY,
        /** Fixed wording, e.g. a product or network name. */
        LITERAL,
        /** Several texts joined with the separator {@code key}. */
        JOIN,
        /** Point in time in the date pattern {@code key}; parameters: Instant, time zone. */
        DATE,
        /** The key if present, otherwise the fallback key from parameter 0. */
        OPTIONAL
    }

    public Text {
        args = List.copyOf(args);
    }

    /** Translation key; parameters may themselves be texts. */
    public static Text of(String key, Object... args) {
        List<Serializable> list = new ArrayList<>(args.length);
        for (Object a : args) {
            list.add(a instanceof Serializable s ? s : String.valueOf(a));
        }
        return new Text(Kind.KEY, key, list);
    }

    /** Fixed wording that is not translated. null yields null. */
    public static Text literal(String text) {
        return text == null ? null : new Text(Kind.LITERAL, null, List.of(text));
    }

    /** Joins the texts with the separator; null entries are skipped. */
    public static Text join(String separator, Text... parts) {
        return join(separator, java.util.Arrays.asList(parts));
    }

    public static Text join(String separator, List<Text> parts) {
        List<Serializable> list = new ArrayList<>();
        for (Text t : parts) {
            if (t != null) {
                list.add(t);
            }
        }
        return new Text(Kind.JOIN, separator, list);
    }

    /** Point in time, formatted with the date pattern from the translation (e.g. "fmt.date"). */
    public static Text date(Instant instant, String patternKey, ZoneId zone) {
        return new Text(Kind.DATE, patternKey, List.of(instant, zone.getId()));
    }

    /** The key if it exists, otherwise the fallback key. */
    public static Text keyOr(String key, String fallbackKey) {
        return new Text(Kind.OPTIONAL, key, List.of(fallbackKey));
    }

    /** Translates into the current language; for display, use {@link I18n#t(Text)}. */
    @Override
    public String toString() {
        return I18n.t(this);
    }
}
