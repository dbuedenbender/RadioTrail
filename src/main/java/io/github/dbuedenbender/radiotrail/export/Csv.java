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
            w.write('﻿'); // BOM so that Excel detects UTF-8
            w.write(String.join(SEP, header.split(";")) + "\r\n");
            for (T row : rows) {
                w.write(String.join(SEP, columns.apply(row)));
                w.write("\r\n");
            }
        }
    }

    /**
     * Text; if it contains separators, quotes or line breaks, it is put in quotes.
     * If it starts like a formula, it gets an apostrophe prefix: SSIDs and device names come from third-party
     * transmitters, and Excel would otherwise execute "=...". null becomes empty.
     */
    public static String text(String value) {
        if (value == null) {
            return "";
        }
        if (!value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0) {
            value = "'" + value;
        }
        return value.contains(SEP) || value.contains("\"") || value.contains("\n") || value.contains("\r")
                ? "\"" + value.replace("\"", "\"\"") + "\"" : value;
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
