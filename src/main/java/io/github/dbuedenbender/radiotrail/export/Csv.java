package io.github.dbuedenbender.radiotrail.export;

import io.github.dbuedenbender.radiotrail.i18n.I18n;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.function.Function;

/**
 * CSV for Excel: UTF-8 with BOM, number format and separator according to the Windows region
 * (German: comma and semicolon), so that Excel opens the file correctly on double-click.
 */
public final class Csv {

    private static final Locale CSV_LOCALE = I18n.systemFormat();
    /** Field separator matching the decimal separator of the region. */
    public static final String SEP = DecimalFormatSymbols.getInstance(CSV_LOCALE).getDecimalSeparator() == ',' ? ";" : ",";

    private Csv() {
    }

    /**
     * Writes a table.
     *
     * @param header  column titles separated by ";" (from the translation)
     * @param columns field values per row; already prepared with {@link #text}, {@link #num} etc.
     */
    public static <T> void write(Path file, String header, Iterable<T> rows, Function<T, String[]> columns)
            throws IOException {
        try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            w.write(head(header));
            for (T row : rows) {
                w.write(line(columns.apply(row)));
            }
        }
    }

    /** Start of a file: byte order mark, so that Excel detects UTF-8, and the column titles separated by ";". */
    public static String head(String header) {
        return "\uFEFF" + line(header.split(";"));
    }

    /** One row including the line break. */
    public static String line(String[] fields) {
        return String.join(SEP, fields) + "\r\n";
    }

    /**
     * Text without control characters; if it contains separators, quotes or line breaks, it is put in quotes.
     * If it starts like a formula, it gets an apostrophe prefix: SSIDs, device names and notes in opened files come
     * from third parties, and Excel would otherwise execute "=...". The same applies after every separator and line
     * break in the text, because in a region with the other separator Excel splits there in spite of the quotes.
     * null becomes empty.
     */
    public static String text(String value) {
        if (value == null) {
            return "";
        }
        value = withoutControlCharacters(value);
        StringBuilder text = new StringBuilder(value.length() + 2);
        boolean cellStart = true;
        for (int i = 0; i < value.length(); i++) {
            if (cellStart && startsFormula(value, i)) {
                text.append('\'');
            }
            text.append(value.charAt(i));
            cellStart = isCellStartAfter(value.charAt(i), cellStart);
        }
        return text.chars().anyMatch(c -> ";,\t\r\n\"".indexOf(c) >= 0)
                ? "\"" + text.toString().replace("\"", "\"\"") + "\"" : text.toString();
    }

    /** Reverse of {@link #text} for a field whose quotes are already removed: without the added apostrophes. */
    public static String original(String field) {
        StringBuilder text = new StringBuilder(field.length());
        boolean cellStart = true;
        for (int i = 0; i < field.length(); i++) {
            char c = field.charAt(i);
            if (!cellStart || c != '\'' || !startsFormula(field, i + 1)) {
                text.append(c);
                cellStart = isCellStartAfter(c, cellStart);
            }
        }
        return text.toString();
    }

    private static boolean startsFormula(String text, int index) {
        return index < text.length() && "=+-@\t\r".indexOf(text.charAt(index)) >= 0;
    }

    /** Quotes at the start of a cell do not count: Excel drops them. */
    private static boolean isCellStartAfter(char c, boolean cellStart) {
        return ";,\t\r\n".indexOf(c) >= 0 || cellStart && c == '"';
    }

    /** Keeps tabs and line breaks. Excel drops a NUL, so that a formula behind it would be executed. */
    public static String withoutControlCharacters(String text) {
        return text.codePoints().filter(c -> !Character.isISOControl(c) || c == '\t' || c == '\n' || c == '\r')
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    /** Number in the region's format; NaN becomes empty. */
    public static String num(double value, int decimals) {
        return Double.isNaN(value) ? "" : String.format(CSV_LOCALE, "%." + decimals + "f", value);
    }

    /** Like {@link #num(double, int)}, null becomes empty. */
    public static String num(Double value, int decimals) {
        return value == null ? "" : num(value.doubleValue(), decimals);
    }

    /** Any value as text, null becomes empty. */
    public static String opt(Object value) {
        return value == null ? "" : value.toString();
    }

    public static String yesNo(boolean value) {
        return I18n.t(value ? "common.yes" : "common.no");
    }
}
